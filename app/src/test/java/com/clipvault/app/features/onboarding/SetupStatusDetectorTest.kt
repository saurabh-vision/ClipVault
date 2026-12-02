package com.clipvault.app.features.onboarding

import com.clipvault.app.features.clips.SetupStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStatusDetectorTest {

    @Test
    fun buildWizardSteps_includesOemOnlyForAggressiveManufacturers() {
        val nonOemSteps = SetupStatusDetector.buildWizardSteps(isOemDevice = false)
        assertFalse(nonOemSteps.contains(WizardStepId.OEM_BACKGROUND))
        assertEquals(7, nonOemSteps.size)

        val oemSteps = SetupStatusDetector.buildWizardSteps(isOemDevice = true)
        assertTrue(oemSteps.contains(WizardStepId.OEM_BACKGROUND))
        assertEquals(8, oemSteps.size)
        assertEquals(WizardStepId.WELCOME, oemSteps.first())
        assertEquals(WizardStepId.DONE, oemSteps.last())
    }

    @Test
    fun isAggressiveBatteryOem_detectsListedManufacturersCaseInsensitively() {
        assertTrue(SetupStatusDetector.isAggressiveBatteryOem("Xiaomi"))
        assertTrue(SetupStatusDetector.isAggressiveBatteryOem("REDMI"))
        assertTrue(SetupStatusDetector.isAggressiveBatteryOem("samsung"))
        assertTrue(SetupStatusDetector.isAggressiveBatteryOem("OnePlus"))
        assertTrue(SetupStatusDetector.isAggressiveBatteryOem("realme"))
        assertTrue(SetupStatusDetector.isAggressiveBatteryOem("vivo"))
        assertTrue(SetupStatusDetector.isAggressiveBatteryOem("HUAWEI"))
        assertFalse(SetupStatusDetector.isAggressiveBatteryOem("Google"))
        assertFalse(SetupStatusDetector.isAggressiveBatteryOem(""))
    }

    @Test
    fun firstIncompleteRequiredStepIndex_resumesAtFirstIncompleteRequiredStep() {
        val steps = SetupStatusDetector.buildWizardSteps(isOemDevice = true)
        assertEquals(
            steps.indexOf(WizardStepId.ENABLE_KEYBOARD),
            SetupStatusDetector.firstIncompleteRequiredStepIndex(
                steps = steps,
                isKeyboardEnabled = false,
                isKeyboardSelected = false,
            ),
        )
        assertEquals(
            steps.indexOf(WizardStepId.SELECT_KEYBOARD),
            SetupStatusDetector.firstIncompleteRequiredStepIndex(
                steps = steps,
                isKeyboardEnabled = true,
                isKeyboardSelected = false,
            ),
        )
        assertEquals(
            0,
            SetupStatusDetector.firstIncompleteRequiredStepIndex(
                steps = steps,
                isKeyboardEnabled = true,
                isKeyboardSelected = true,
            ),
        )
    }

    @Test
    fun setupCardVisibility_showsOnlyWhenKeyboardIncompleteAndTileNotConfirmed() {
        assertTrue(
            SetupStatusDetector.shouldShowSetupCard(
                SetupStatus(isKeyboardEnabled = false, isKeyboardSelected = false, isTileConfirmed = false),
            ),
        )
        assertTrue(
            SetupStatusDetector.shouldShowSetupCard(
                SetupStatus(isKeyboardEnabled = true, isKeyboardSelected = false, isTileConfirmed = false),
            ),
        )
        assertFalse(
            SetupStatusDetector.shouldShowSetupCard(
                SetupStatus(isKeyboardEnabled = true, isKeyboardSelected = true, isTileConfirmed = false),
            ),
        )
        assertFalse(
            SetupStatusDetector.shouldShowSetupCard(
                SetupStatus(isKeyboardEnabled = false, isKeyboardSelected = false, isTileConfirmed = true),
            ),
        )
    }

    @Test
    fun oemCardVisibility_showsOnlyOnOemDevicesWhenNotDismissed() {
        assertTrue(
            SetupStatusDetector.shouldShowOemCard(
                SetupStatus(isOemDevice = true, isOemTipDismissed = false),
            ),
        )
        assertFalse(
            SetupStatusDetector.shouldShowOemCard(
                SetupStatus(isOemDevice = true, isOemTipDismissed = true),
            ),
        )
        assertFalse(
            SetupStatusDetector.shouldShowOemCard(
                SetupStatus(isOemDevice = false, isOemTipDismissed = false),
            ),
        )
    }
}
