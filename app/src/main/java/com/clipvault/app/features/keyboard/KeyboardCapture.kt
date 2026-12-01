package com.clipvault.app.features.keyboard

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.clips.ClipClassifier
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.clips.SaveResult
import com.clipvault.app.features.clips.SensitivityHint
import com.clipvault.app.features.stats.StatsCounterType
import com.clipvault.app.features.stats.StatsCounters
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Data model for a raw text clip captured from the system clipboard.
 */
data class CapturedClip(
    val text: String,
    val isSensitiveFlag: Boolean = false,
    val mimeTypes: List<String> = emptyList(),
)

/**
 * Abstraction over Android's [android.content.ClipboardManager].
 *
 * Privacy Invariants:
 * 1. Read ONLY plain-text items via `ClipData.Item.text`.
 * 2. NEVER call `coerceToText` and NEVER resolve content URIs or content providers.
 * 3. Ignore non-text clips (images, files, HTML without plain text).
 * 4. Fails closed (returns null) on [SecurityException] or runtime errors.
 */
interface ClipboardSource {
    fun registerListener(listener: () -> Unit)
    fun unregisterListener()
    fun readCurrentClip(): CapturedClip?
}

/**
 * Production implementation of [ClipboardSource] backed by Android's [ClipboardManager].
 */
@Singleton
class DefaultClipboardSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ClipboardSource {

    private val clipboardManager: ClipboardManager? by lazy {
        try {
            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        } catch (_: Exception) {
            null
        }
    }

    private var activeListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private val listenerLock = Any()

    override fun registerListener(listener: () -> Unit) {
        synchronized(listenerLock) {
            val cm = clipboardManager ?: return
            unregisterListenerLocked()

            val newListener = ClipboardManager.OnPrimaryClipChangedListener {
                listener()
            }
            try {
                cm.addPrimaryClipChangedListener(newListener)
                activeListener = newListener
            } catch (_: Exception) {
                activeListener = null
            }
        }
    }

    override fun unregisterListener() {
        synchronized(listenerLock) {
            unregisterListenerLocked()
        }
    }

    private fun unregisterListenerLocked() {
        val cm = clipboardManager
        val listener = activeListener
        if (cm != null && listener != null) {
            try {
                cm.removePrimaryClipChangedListener(listener)
            } catch (_: Exception) {
                // Ignore failure on unregister
            }
        }
        activeListener = null
    }

    override fun readCurrentClip(): CapturedClip? {
        val cm = clipboardManager ?: return null
        return try {
            readPrimaryClip(cm)
        } catch (_: SecurityException) {
            // Android 10+ clipboard access restriction or sandbox boundary; fail closed
            null
        } catch (_: Exception) {
            // Any other runtime failure; fail closed
            null
        }
    }

    private fun readPrimaryClip(cm: ClipboardManager): CapturedClip? {
        if (!cm.hasPrimaryClip()) return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null

        val item = clip.getItemAt(0)
        // Strict security: Only read explicit plain text. Never coerce URIs or HTML.
        val rawText = item.text?.toString() ?: return null
        if (rawText.isBlank()) return null

        val isSensitive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            false
        }

        return CapturedClip(
            text = rawText,
            isSensitiveFlag = isSensitive,
            mimeTypes = extractMimeTypes(clip.description),
        )
    }

    private fun extractMimeTypes(desc: ClipDescription?): List<String> {
        if (desc == null) return emptyList()
        val mimeTypes = mutableListOf<String>()
        for (i in 0 until desc.mimeTypeCount) {
            desc.getMimeType(i)?.let { mimeTypes.add(it) }
        }
        return mimeTypes
    }
}

/**
 * Reasons why a captured clipboard item was skipped from persistence.
 */
enum class SkipReason {
    DISABLED,
    PAUSED,
    OWN_WRITE,
    DEBOUNCED,
    BLANK_OR_NON_TEXT,
    SYSTEM_SENSITIVE,
    PASSWORD_FIELD,
    INCOGNITO_FIELD,
    SENSITIVE_CONTENT,
    EXCLUDED_APP,
    RULE,
    IGNORED,
    STORAGE_UNAVAILABLE,
}

/**
 * Lightweight events emitted after processing clipboard captures.
 */
sealed interface CaptureEvent {
    data class Saved(val clipId: Long) : CaptureEvent
    data class Merged(val clipId: Long) : CaptureEvent
    data class Skipped(val reason: SkipReason) : CaptureEvent
}

/**
 * Central coordinator responsible for processing, filtering, and saving clipboard captures
 * while ClipVault Keyboard is active.
 */
@Singleton
@Suppress("LongParameterList")
class CaptureCoordinator @Inject constructor(
    private val clipboardSource: ClipboardSource,
    private val capturePreferences: CapturePreferences,
    private val keyboardStateHolder: KeyboardStateHolder,
    private val clipboardHelper: ClipboardHelper,
    private val clipRepository: ClipRepository,
    private val timeProvider: TimeProvider,
    private val classifier: ClipClassifier,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val databaseProvider: DatabaseProvider? = null,
    private val ruleApplier: com.clipvault.app.features.rules.RuleApplier? = null,
    private val statsCounters: StatsCounters? = null,
) {
    private val coordinatorScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _captureEvents = MutableSharedFlow<CaptureEvent>(extraBufferCapacity = 64)
    val captureEvents: SharedFlow<CaptureEvent> = _captureEvents.asSharedFlow()

    private var lastProcessedHash: String? = null
    private var lastProcessedTime: Long = 0L
    private var isListening: Boolean = false
    private val lock = Any()

    fun startListening() {
        synchronized(lock) {
            if (isListening) return
            isListening = true
            clipboardSource.registerListener {
                onClipboardChanged()
            }
        }
    }

    fun stopListening() {
        synchronized(lock) {
            isListening = false
            clipboardSource.unregisterListener()
        }
    }

    fun performCatchUpRead() {
        coordinatorScope.launch(ioDispatcher) {
            try {
                val inputContext = keyboardStateHolder.contextState.value
                val settings = capturePreferences.captureSettingsFlow.first()
                if (com.clipvault.app.features.rules.ExcludedApps.isAppExcluded(
                        sourcePackage = inputContext.sourcePackage,
                        excludedPackages = settings.excludedPackages,
                    )
                ) {
                    emitAndReturn(CaptureEvent.Skipped(SkipReason.EXCLUDED_APP))
                    return@launch
                }
                val clip = clipboardSource.readCurrentClip() ?: return@launch
                val hash = ContentHasher.sha256Hex(ContentHasher.normalize(clip.text))
                if (hash != lastProcessedHash) {
                    processClip(clip)
                }
            } catch (_: Exception) {
                // Fail closed
            }
        }
    }

    private fun onClipboardChanged() {
        coordinatorScope.launch(ioDispatcher) {
            try {
                val clip = clipboardSource.readCurrentClip() ?: return@launch
                processClip(clip)
            } catch (_: Exception) {
                // Fail closed
            }
        }
    }

    suspend fun processClip(clip: CapturedClip): CaptureEvent {
        val now = timeProvider.nowMillis()
        val settings = capturePreferences.captureSettingsFlow.first()
        val hash = ContentHasher.sha256Hex(ContentHasher.normalize(clip.text))

        val skipReason = checkSkipReason(clip, hash, now, settings)
        if (skipReason != null) {
            return emitAndReturn(CaptureEvent.Skipped(skipReason))
        }

        val isSystemSensitive = clip.isSensitiveFlag && settings.saveSystemSensitive
        val sensitiveHintOverride = if (isSystemSensitive) true else null
        val saveOptions = evaluateRulesForKeyboard(
            content = clip.text,
            sensitiveHintOverride = sensitiveHintOverride,
            now = now,
        )
        if (ruleApplier != null && saveOptions == null) {
            return emitAndReturn(CaptureEvent.Skipped(SkipReason.RULE))
        }
        val saveResult = clipRepository.saveClip(
            content = clip.text,
            source = ClipSource.KEYBOARD,
            sourcePackage = null,
            isSensitive = sensitiveHintOverride,
            options = saveOptions,
        )

        synchronized(lock) {
            lastProcessedHash = hash
            lastProcessedTime = now
        }

        val event = when (saveResult) {
            is SaveResult.Created -> CaptureEvent.Saved(saveResult.id)
            is SaveResult.Merged -> CaptureEvent.Merged(saveResult.id)
            is SaveResult.Ignored -> CaptureEvent.Skipped(SkipReason.IGNORED)
        }
        return emitAndReturn(event)
    }

    private suspend fun evaluateRulesForKeyboard(
        content: String,
        sensitiveHintOverride: Boolean?,
        now: Long,
    ): com.clipvault.app.features.clips.SaveOptions? {
        val applier = ruleApplier ?: return null
        val classification = classifier.classify(content)
        val applied = applier.evaluate(
            classification = classification,
            content = content,
            source = ClipSource.KEYBOARD,
            isSensitiveOverride = sensitiveHintOverride,
        )
        if (applied.outcome.dontSave) {
            return null
        }
        return com.clipvault.app.features.clips.SaveOptions(
            expiresAtOverride = applied.effectiveExpireDurationMillis?.let { now + it },
            forceSensitive = if (applied.effectiveSensitive) true else null,
            folderId = applied.outcome.folderId,
            ruleContext = com.clipvault.app.features.rules.RuleContext(ClipSource.KEYBOARD),
            skipRules = true,
        )
    }

    private fun checkSkipReason(
        clip: CapturedClip,
        hash: String,
        now: Long,
        settings: CaptureSettings,
    ): SkipReason? {
        if (databaseProvider != null && databaseProvider.state.value !is DatabaseState.Ready) {
            return SkipReason.STORAGE_UNAVAILABLE
        }
        if (!settings.autoCaptureEnabled) return SkipReason.DISABLED
        if (settings.isPaused(now)) return SkipReason.PAUSED
        if (clipboardHelper.isLastWrittenHash(hash)) {
            synchronized(lock) {
                lastProcessedHash = hash
                lastProcessedTime = now
            }
            return SkipReason.OWN_WRITE
        }
        val inputContext = keyboardStateHolder.contextState.value
        if (com.clipvault.app.features.rules.ExcludedApps.isAppExcluded(
                sourcePackage = inputContext.sourcePackage,
                excludedPackages = settings.excludedPackages,
            )
        ) {
            return SkipReason.EXCLUDED_APP
        }
        synchronized(lock) {
            if (hash == lastProcessedHash && (now - lastProcessedTime <= DEBOUNCE_WINDOW_MILLIS)) {
                return SkipReason.DEBOUNCED
            }
        }
        if (clip.text.isBlank()) return SkipReason.BLANK_OR_NON_TEXT
        if (clip.isSensitiveFlag && !settings.saveSystemSensitive) return SkipReason.SYSTEM_SENSITIVE

        return checkContextAndSensitivity(clip, settings)
    }

    private fun checkContextAndSensitivity(
        clip: CapturedClip,
        settings: CaptureSettings,
    ): SkipReason? {
        val inputContext = keyboardStateHolder.contextState.value
        if (inputContext.isPasswordField) return SkipReason.PASSWORD_FIELD
        if (inputContext.isIncognito && settings.skipIncognitoFields) return SkipReason.INCOGNITO_FIELD

        val classification = classifier.classify(clip.text)
        if (classification.sensitivity != SensitivityHint.NONE &&
            settings.sensitiveHandling == SensitiveHandling.DONT_SAVE
        ) {
            return SkipReason.SENSITIVE_CONTENT
        }

        return null
    }

    private fun emitAndReturn(event: CaptureEvent): CaptureEvent {
        _captureEvents.tryEmit(event)
        when (event) {
            is CaptureEvent.Saved -> statsCounters?.increment(StatsCounterType.CAPTURED)
            is CaptureEvent.Merged -> statsCounters?.increment(StatsCounterType.MERGED)
            is CaptureEvent.Skipped -> {
                when (event.reason) {
                    SkipReason.SYSTEM_SENSITIVE,
                    SkipReason.PASSWORD_FIELD,
                    SkipReason.INCOGNITO_FIELD,
                    SkipReason.SENSITIVE_CONTENT -> {
                        statsCounters?.increment(StatsCounterType.SENSITIVE_BLOCKED)
                    }
                    else -> Unit
                }
            }
        }
        return event
    }

    companion object {
        const val DEBOUNCE_WINDOW_MILLIS: Long = 1000L
    }
}

