package com.clipvault.app.features.keyboard

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Interface for checking system status of the ClipVault IME and launching system configuration.
 */
interface KeyboardStatusChecker {
    fun isEnabled(): Boolean
    fun isSelected(): Boolean
    fun createInputMethodSettingsIntent(): Intent
    fun showInputMethodPicker()
}

@Singleton
class DefaultKeyboardStatusChecker @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : KeyboardStatusChecker {

    override fun isEnabled(): Boolean {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return false
        val enabledList = imm.enabledInputMethodList ?: return false
        val pkg = context.packageName
        return enabledList.any { it.packageName == pkg }
    }

    override fun isSelected(): Boolean {
        val defaultIme = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD,
        ) ?: return false
        return defaultIme.startsWith(context.packageName)
    }

    override fun createInputMethodSettingsIntent(): Intent {
        return Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun showInputMethodPicker() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }
}

/**
 * Snapshot of keyboard enablement and selection status.
 */
data class KeyboardStatusState(
    val isEnabled: Boolean = false,
    val isSelected: Boolean = false,
) {
    val isBothDone: Boolean
        get() = isEnabled && isSelected
}

/**
 * Lightweight observer that polls system keyboard status until both steps are completed
 * or until the observation scope is cancelled.
 */
@Singleton
class KeyboardStatusObserver @Inject constructor(
    private val checker: KeyboardStatusChecker,
) {
    fun observeStatus(pollIntervalMillis: Long = DEFAULT_POLL_INTERVAL_MILLIS): Flow<KeyboardStatusState> = flow {
        while (currentCoroutineContext().isActive) {
            val state = KeyboardStatusState(
                isEnabled = checker.isEnabled(),
                isSelected = checker.isSelected(),
            )
            emit(state)

            if (state.isBothDone) {
                break
            }

            delay(pollIntervalMillis)
        }
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MILLIS: Long = 1000L
    }
}

