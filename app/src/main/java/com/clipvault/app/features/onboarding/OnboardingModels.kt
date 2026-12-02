package com.clipvault.app.features.onboarding

/**
 * State representing the user's progress through the first-run onboarding wizard.
 */
data class OnboardingUiState(
    val currentPage: Int = 0,
    val steps: List<WizardStepId> = SetupStatusDetector.buildWizardSteps(isOemDevice = false),
    val isKeyboardEnabled: Boolean = false,
    val isKeyboardSelected: Boolean = false,
    val isTileConfirmed: Boolean = false,
    val isTryItSaved: Boolean = false,
    val isVaultSetUp: Boolean = false,
    val isOemBatteryPromptNeeded: Boolean = false,
    val isOemBatteryDone: Boolean = false,
    val isOemBatterySkipped: Boolean = false,
    val oemName: String = "",
    val isChecking: Boolean = false,
    val isReplay: Boolean = false,
) {
    val currentStep: WizardStepId
        get() = steps.getOrElse(currentPage) { WizardStepId.WELCOME }

    val totalSteps: Int
        get() = steps.size

    val isBothDone: Boolean
        get() = isKeyboardEnabled && isKeyboardSelected

    val isAllStepsDone: Boolean
        get() = isKeyboardEnabled && isKeyboardSelected && isVaultSetUp

    companion object {
        const val PAGE_WELCOME = 0
        const val PAGE_ENABLE_KEYBOARD = 1
        const val PAGE_ALL_SET = 2
        const val TOTAL_PAGES = 3
    }
}
