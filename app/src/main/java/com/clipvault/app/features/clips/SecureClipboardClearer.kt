package com.clipvault.app.features.clips

import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.PendingClearRecord
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.di.ApplicationScope
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.stats.StatsCounterType
import com.clipvault.app.features.stats.StatsCounters
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight events emitted during clipboard auto-clearing lifecycles.
 * Contains purely structural metadata; never secret or clipboard contents.
 */
sealed interface ClearEvent {
    data class Scheduled(val delay: ClearDelay) : ClearEvent
    data object Cleared : ClearEvent
    data object SkippedChanged : ClearEvent
}

/**
 * Service managing automatic clearing of sensitive clipboard contents after a configured delay.
 */
interface SecureClipboardClearer {
    /**
     * Flow of clear lifecycle events for observation and UI telemetry.
     */
    val clearEvents: Flow<ClearEvent>

    /**
     * Schedules a clipboard clear for a secret matching [writtenTextHash] after [delay].
     * If [delay] is omitted or null, the user's persisted [ClearDelay] setting is used.
     * Replaces any existing scheduled clear.
     */
    fun scheduleClear(writtenTextHash: String, delay: ClearDelay? = null)

    /**
     * Convenience overload accepting plaintext secret: normalizes and hashes the text
     * and schedules with the active user preference delay.
     */
    fun scheduleClear(secretText: String)

    /**
     * Cancels any pending clipboard clear without modifying the clipboard.
     */
    fun cancel()

    /**
     * Inspects persisted pending clear records and runs overdue clears or resumes remaining delays.
     */
    fun checkCatchUp()
}

/**
 * Production implementation of [SecureClipboardClearer].
 *
 * Privacy & Safety Guarantees:
 * 1. Safe timeout: If the clipboard content changed before timeout, clear is skipped.
 * 2. Background restriction fallback: If Android 10+ restricts background reads, clear is
 *    attempted only if ClipVault's write remains the latest known write.
 * 3. Process death resilience: Deadlines and hashes are persisted in DataStore for catch-up.
 * 4. Zero capture loop: Clears set empty text and record an own-write hash to avoid re-capture.
 */
@Singleton
@Suppress("LongParameterList")
class DefaultSecureClipboardClearer @Inject constructor(
    private val clipboardHelper: ClipboardHelper,
    private val securityPreferences: SecurityPreferences,
    private val lockManager: LockManager,
    private val timeProvider: TimeProvider,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val statsCounters: StatsCounters? = null,
) : SecureClipboardClearer {

    private val _clearEvents = MutableSharedFlow<ClearEvent>(extraBufferCapacity = 64)
    override val clearEvents: Flow<ClearEvent> = _clearEvents.asSharedFlow()

    private var activeJob: Job? = null
    private var pendingHash: String? = null
    private val lock = Any()

    init {
        // Observe lock state: immediately clear when vault locks if clearOnLock is enabled
        scope.launch(ioDispatcher) {
            lockManager.state.collect { state ->
                if (state is LockState.Locked) {
                    onVaultLocked()
                } else if (state is LockState.Unlocked) {
                    checkCatchUp()
                }
            }
        }

        // Run catch-up on application initialization
        scope.launch(ioDispatcher) {
            checkCatchUp()
        }
    }

    override fun scheduleClear(writtenTextHash: String, delay: ClearDelay?) {
        scope.launch(ioDispatcher) {
            val effectiveDelay = delay ?: securityPreferences.securitySettingsFlow.first().clearDelay
            if (effectiveDelay == ClearDelay.OFF) {
                cancel()
                return@launch
            }

            val now = timeProvider.nowMillis()
            val deadline = now + effectiveDelay.durationMillis

            synchronized(lock) {
                activeJob?.cancel()
                pendingHash = writtenTextHash
                activeJob = scope.launch(ioDispatcher) {
                    delay(effectiveDelay.durationMillis)
                    executeClearCheck(writtenTextHash)
                }
            }

            securityPreferences.setPendingClear(
                PendingClearRecord(deadlineEpochMs = deadline, writtenTextHash = writtenTextHash),
            )
            _clearEvents.tryEmit(ClearEvent.Scheduled(effectiveDelay))
        }
    }

    override fun scheduleClear(secretText: String) {
        val hash = ContentHasher.sha256Hex(ContentHasher.normalize(secretText))
        scheduleClear(writtenTextHash = hash, delay = null)
    }

    override fun cancel() {
        synchronized(lock) {
            activeJob?.cancel()
            activeJob = null
            pendingHash = null
        }
        scope.launch(ioDispatcher) {
            securityPreferences.clearPendingClear()
        }
    }

    override fun checkCatchUp() {
        scope.launch(ioDispatcher) {
            val record = securityPreferences.pendingClearFlow.first() ?: return@launch
            val now = timeProvider.nowMillis()

            if (now >= record.deadlineEpochMs) {
                executeClearCheck(record.writtenTextHash)
            } else {
                val remainingMillis = record.deadlineEpochMs - now
                synchronized(lock) {
                    if (activeJob?.isActive == true) return@launch
                    pendingHash = record.writtenTextHash
                    activeJob = scope.launch(ioDispatcher) {
                        delay(remainingMillis)
                        executeClearCheck(record.writtenTextHash)
                    }
                }
            }
        }
    }

    private suspend fun onVaultLocked() {
        val settings = securityPreferences.securitySettingsFlow.first()
        if (!settings.clearOnLock) return

        val hashToClear: String?
        synchronized(lock) {
            hashToClear = pendingHash
            activeJob?.cancel()
            activeJob = null
            pendingHash = null
        }

        if (hashToClear != null) {
            executeClearCheck(hashToClear)
        } else {
            // Also check persisted record in case process died while locked
            val record = securityPreferences.pendingClearFlow.first()
            if (record != null) {
                executeClearCheck(record.writtenTextHash)
            }
        }
    }

    private fun executeClearCheck(expectedHash: String) {
        synchronized(lock) {
            if (pendingHash != null && pendingHash != expectedHash) {
                return
            }
            activeJob = null
            pendingHash = null
        }

        val currentText = clipboardHelper.readPrimaryClipText()
        if (currentText != null) {
            val currentHash = ContentHasher.sha256Hex(ContentHasher.normalize(currentText))
            if (currentHash == expectedHash) {
                clipboardHelper.clear()
                _clearEvents.tryEmit(ClearEvent.Cleared)
                statsCounters?.increment(StatsCounterType.CLIPBOARD_AUTO_CLEARED)
            } else {
                _clearEvents.tryEmit(ClearEvent.SkippedChanged)
            }
        } else {
            // Background read restricted or clipboard empty
            if (clipboardHelper.isLastWrittenHash(expectedHash)) {
                clipboardHelper.clear()
                _clearEvents.tryEmit(ClearEvent.Cleared)
                statsCounters?.increment(StatsCounterType.CLIPBOARD_AUTO_CLEARED)
            } else {
                _clearEvents.tryEmit(ClearEvent.SkippedChanged)
            }
        }

        scope.launch(ioDispatcher) {
            securityPreferences.clearPendingClear()
        }
    }
}

/**
 * Default no-op implementation of [SecureClipboardClearer] retained for test mocking.
 */
@Singleton
@Suppress("EmptyFunctionBlock")
class NoOpSecureClipboardClearer @Inject constructor() : SecureClipboardClearer {
    override val clearEvents: Flow<ClearEvent> = MutableSharedFlow()
    override fun scheduleClear(writtenTextHash: String, delay: ClearDelay?) {}
    override fun scheduleClear(secretText: String) {}
    override fun cancel() {}
    override fun checkCatchUp() {}
}
