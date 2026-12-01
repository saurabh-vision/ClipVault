package com.clipvault.app.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.di.ApplicationScope
import com.clipvault.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Represents the authentication and presence state of the encrypted vault.
 */
sealed interface LockState {
    /** Vault has not been initialized with a master passphrase yet. */
    data object SetupRequired : LockState

    /** Vault is initialized but locked in memory; requires user authentication. */
    data object Locked : LockState

    /** Vault is unlocked with an active [VaultSession] holding decrypted key material. */
    data class Unlocked(val session: VaultSession) : LockState
}

/**
 * Application-wide manager orchestrating vault unlock states, auto-lock timeouts,
 * screen-off locking, and inactivity tracking.
 *
 * Security Invariants:
 * 1. Background timeout is evaluated using monotonic [TimeProvider.elapsedRealtime] to
 *    prevent clock-tampering bypasses.
 * 2. Calling [lock] wipes active [VaultSession] keys from memory immediately.
 * 3. Inactivity idle timer is strictly scoped to visible vault screens and resets on touch events.
 * 4. IME/keyboard instances read [state] and [isUnlocked] reactively without credential entry.
 */
@Singleton
@Suppress("TooManyFunctions")
class LockManager @Inject constructor(
    private val vaultKeyManager: VaultKeyManager,
    private val securityPreferences: SecurityPreferences,
    private val timeProvider: TimeProvider,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val _state = MutableStateFlow<LockState>(
        if (vaultKeyManager.isVaultSetUp()) LockState.Locked else LockState.SetupRequired,
    )
    val state: StateFlow<LockState> = _state.asStateFlow()

    private val _isUnlocked = MutableStateFlow(_state.value is LockState.Unlocked)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    /**
     * Returns the active [VaultSession] if unlocked, or null if locked/uninitialized.
     */
    fun getUnlockedSession(): VaultSession? {
        val current = _state.value
        return if (current is LockState.Unlocked && !current.session.isLocked) {
            current.session
        } else {
            null
        }
    }

    @Volatile
    private var currentSettings: SecuritySettings = SecuritySettings()

    private var backgroundTimestamp: Long = 0L
    private var isVaultScreenVisible: Boolean = false
    private var idleJob: Job? = null

    private val settingsJob: Job = scope.launch(ioDispatcher) {
        securityPreferences.securitySettingsFlow.collect { settings ->
            currentSettings = settings
        }
    }

    /**
     * Registers process lifecycle observers and screen-off broadcast receiver.
     */
    fun registerLifecycleObservers(context: Context) {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                onAppForegrounded()
            }

            override fun onStop(owner: LifecycleOwner) {
                onAppBackgrounded()
            }
        })

        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    onScreenOff()
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /**
     * Updates state when authentication successfully produces an active [session].
     */
    fun onUnlocked(session: VaultSession) {
        _state.value = LockState.Unlocked(session)
        _isUnlocked.value = true
        if (isVaultScreenVisible) {
            resetIdleTimer()
        }
    }

    /**
     * Locks the vault immediately, wiping all decrypted key material and canceling idle jobs.
     */
    fun lock() {
        val currentState = _state.value
        if (currentState is LockState.Unlocked) {
            currentState.session.lock()
        }
        cancelIdleTimer()
        com.clipvault.app.features.scan.ScanHandoffHolder.wipe()
        com.clipvault.app.features.autofill.PendingSaveHolder.clear()
        val newState = if (vaultKeyManager.isVaultSetUp()) LockState.Locked else LockState.SetupRequired
        _state.value = newState
        _isUnlocked.value = false
    }

    /**
     * Re-evaluates vault setup status (e.g. after setup completion or vault wipe).
     */
    fun refreshState() {
        if (_state.value !is LockState.Unlocked) {
            val newState = if (vaultKeyManager.isVaultSetUp()) LockState.Locked else LockState.SetupRequired
            _state.value = newState
            _isUnlocked.value = false
        }
    }

    /**
     * Cancels standing background observers and timers.
     */
    fun cancel() {
        settingsJob.cancel()
        cancelIdleTimer()
    }

    /**
     * Triggered when the app enters the background.
     */
    fun onAppBackgrounded() {
        backgroundTimestamp = timeProvider.elapsedRealtime()
        if (currentSettings.autoLockTimeout == AutoLockTimeout.IMMEDIATE) {
            lock()
        }
    }

    /**
     * Triggered when the app returns to the foreground.
     */
    fun onAppForegrounded() {
        if (_state.value is LockState.Unlocked && backgroundTimestamp > 0L) {
            val elapsed = timeProvider.elapsedRealtime() - backgroundTimestamp
            if (elapsed >= currentSettings.autoLockTimeout.durationMillis) {
                lock()
            }
        }
        backgroundTimestamp = 0L
    }

    /**
     * Triggered when the device screen turns off.
     */
    fun onScreenOff() {
        if (currentSettings.lockOnScreenOff && _state.value is LockState.Unlocked) {
            lock()
        }
    }

    /**
     * Sets whether a vault UI screen is currently active in foreground.
     */
    fun setVaultScreenVisible(visible: Boolean) {
        isVaultScreenVisible = visible
        if (visible && _state.value is LockState.Unlocked) {
            resetIdleTimer()
        } else {
            cancelIdleTimer()
        }
    }

    /**
     * Resets the inactivity idle timer on user touch interaction.
     */
    fun onUserInteraction() {
        if (isVaultScreenVisible && _state.value is LockState.Unlocked) {
            resetIdleTimer()
        }
    }

    private fun resetIdleTimer() {
        cancelIdleTimer()
        if (!isVaultScreenVisible || _state.value !is LockState.Unlocked) return
        val timeoutMillis = currentSettings.autoLockTimeout.durationMillis
        if (timeoutMillis > 0L) {
            idleJob = scope.launch(ioDispatcher) {
                delay(timeoutMillis)
                lock()
            }
        }
    }

    private fun cancelIdleTimer() {
        idleJob?.cancel()
        idleJob = null
    }
}

