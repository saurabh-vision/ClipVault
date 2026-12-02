package com.clipvault.app.features.onboarding

import com.clipvault.app.features.clips.SetupStatus
import java.util.Locale

/**
 * Ordered steps in the beginner onboarding wizard.
 */
enum class WizardStepId(val isRequired: Boolean) {
    WELCOME(isRequired = false),
    ENABLE_KEYBOARD(isRequired = true),
    SELECT_KEYBOARD(isRequired = true),
    ADD_TILE(isRequired = false),
    TRY_IT_NOW(isRequired = false),
    OEM_BACKGROUND(isRequired = false),
    VAULT_SETUP(isRequired = false),
    DONE(isRequired = false),
}

/**
 * Pure, testable setup detection and visibility rules for onboarding and the home screen.
 */
object SetupStatusDetector {

    private val AGGRESSIVE_BATTERY_OEMS = setOf(
        "xiaomi",
        "redmi",
        "poco",
        "oppo",
        "realme",
        "vivo",
        "oneplus",
        "huawei",
        "honor",
        "samsung",
    )

    fun isAggressiveBatteryOem(manufacturer: String): Boolean {
        val normalized = manufacturer.trim().lowercase(Locale.ROOT)
        return AGGRESSIVE_BATTERY_OEMS.any { normalized.contains(it) }
    }

    fun formatOemName(manufacturer: String): String {
        return manufacturer.trim().replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
    }

    fun buildWizardSteps(isOemDevice: Boolean): List<WizardStepId> {
        return WizardStepId.entries.filter { step ->
            step != WizardStepId.OEM_BACKGROUND || isOemDevice
        }
    }

    /**
     * Returns the index of the first incomplete required step, or 0 if all required steps are complete.
     */
    fun firstIncompleteRequiredStepIndex(
        steps: List<WizardStepId>,
        isKeyboardEnabled: Boolean,
        isKeyboardSelected: Boolean,
    ): Int {
        if (!isKeyboardEnabled) {
            return steps.indexOf(WizardStepId.ENABLE_KEYBOARD).coerceAtLeast(0)
        }
        if (!isKeyboardSelected) {
            return steps.indexOf(WizardStepId.SELECT_KEYBOARD).coerceAtLeast(0)
        }
        return 0
    }

    /**
     * Persistent setup card on Clips screen: shown while keyboard is not enabled/selected
     * AND the Quick Settings tile has not been confirmed.
     */
    fun shouldShowSetupCard(status: SetupStatus): Boolean {
        val keyboardReady = status.isKeyboardEnabled && status.isKeyboardSelected
        return !keyboardReady && !status.isTileConfirmed
    }

    /**
     * Separate dismissible OEM battery tip card on Clips screen.
     */
    fun shouldShowOemCard(status: SetupStatus): Boolean {
        return status.isOemDevice && !status.isOemTipDismissed
    }
}
