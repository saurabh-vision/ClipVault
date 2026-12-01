package com.clipvault.app.features.onboarding

/**
 * State representing the user's progress through the first-run onboarding sequence.
 *
 * @property currentPage The active step index (0 = Welcome, 1 = Enable Keyboard, 2 = All Set / Try It).
 * @property isKeyboardEnabled Whether ClipVault Keyboard is enabled in system input method settings.
 * @property isKeyboardSelected Whether ClipVault Keyboard is currently the active default input method.
 * @property isChecking Whether a status check or polling pass is actively executing.
 * @property isReplay True when the guide was re-opened from Settings or About (does not reset data on finish).
 */
data class OnboardingUiState(
    val currentPage: Int = 0,
    val isKeyboardEnabled: Boolean = false,
    val isKeyboardSelected: Boolean = false,
    val isVaultSetUp: Boolean = false,
    val isOemBatteryPromptNeeded: Boolean = false,
    val isOemBatteryDone: Boolean = false,
    val isOemBatterySkipped: Boolean = false,
    val oemName: String = "",
    val isChecking: Boolean = false,
    val isReplay: Boolean = false,
) {
    /**
     * True when both keyboard enablement and selection have completed.
     */
    val isBothDone: Boolean
        get() = isKeyboardEnabled && isKeyboardSelected

    /**
     * True when keyboard setup and vault lock are both completed.
     */
    val isAllStepsDone: Boolean
        get() = isKeyboardEnabled && isKeyboardSelected && isVaultSetUp

    companion object {
        const val PAGE_WELCOME = 0
        const val PAGE_ENABLE_KEYBOARD = 1
        const val PAGE_ALL_SET = 2
        const val TOTAL_PAGES = 3
    }
}

