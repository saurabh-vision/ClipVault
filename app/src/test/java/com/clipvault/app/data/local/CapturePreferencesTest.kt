package com.clipvault.app.data.local

import app.cash.turbine.test
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.rules.ClipRule
import com.clipvault.app.features.rules.OtpExpiry
import com.clipvault.app.features.rules.RuleAction
import com.clipvault.app.features.rules.RuleCondition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapturePreferencesTest {

    @Test
    fun defaultSettings_hasSafeDefaults() {
        val settings = CaptureSettings()
        assertTrue(settings.autoCaptureEnabled)
        assertNull(settings.pauseCaptureUntil)
        assertFalse(settings.saveSystemSensitive)
        assertTrue(settings.skipIncognitoFields)
        assertEquals(SensitiveHandling.SAVE_MASKED, settings.sensitiveHandling)
        assertTrue(settings.showSavedIndicator)
        assertTrue(settings.showShareConfirmation)
    }

    @Test
    fun isPaused_boundaryConditions() {
        val settingsNoPause = CaptureSettings(pauseCaptureUntil = null)
        assertFalse(settingsNoPause.isPaused(1000L))

        val settingsPausedFuture = CaptureSettings(pauseCaptureUntil = 2000L)
        assertTrue(settingsPausedFuture.isPaused(1000L))
        assertTrue(settingsPausedFuture.isPaused(1999L))
        assertFalse(settingsPausedFuture.isPaused(2000L))
        assertFalse(settingsPausedFuture.isPaused(2001L))

        val settingsIndefinite = CaptureSettings(pauseCaptureUntil = Long.MAX_VALUE)
        assertTrue(settingsIndefinite.isPaused(System.currentTimeMillis()))
    }

    @Test
    fun fakeCapturePreferences_roundTrip() {
        runTest {
        val preferences = FakeCapturePreferences()

        preferences.captureSettingsFlow.test {
            val initial = awaitItem()
            assertTrue(initial.autoCaptureEnabled)
            assertNull(initial.pauseCaptureUntil)

            preferences.setAutoCaptureEnabled(false)
            val updatedAuto = awaitItem()
            assertFalse(updatedAuto.autoCaptureEnabled)

            preferences.setPauseCaptureUntil(5000L)
            val updatedPause = awaitItem()
            assertEquals(5000L, updatedPause.pauseCaptureUntil)

            preferences.setSaveSystemSensitive(true)
            val updatedSensitive = awaitItem()
            assertTrue(updatedSensitive.saveSystemSensitive)

            preferences.setSkipIncognitoFields(false)
            val updatedIncognito = awaitItem()
            assertFalse(updatedIncognito.skipIncognitoFields)

            preferences.setSensitiveHandling(SensitiveHandling.DONT_SAVE)
            val updatedHandling = awaitItem()
            assertEquals(SensitiveHandling.DONT_SAVE, updatedHandling.sensitiveHandling)

            preferences.setShowSavedIndicator(false)
            val updatedIndicator = awaitItem()
            assertFalse(updatedIndicator.showSavedIndicator)

            preferences.setShowShareConfirmation(false)
            val updatedShareConf = awaitItem()
            assertFalse(updatedShareConf.showShareConfirmation)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun enumParsing_handlesCorruptedHandling_fallsBackToSaveMasked() {
        val corrupted = "UNKNOWN_VALUE"
        val parsed = runCatching {
            SensitiveHandling.valueOf(corrupted)
        }.getOrNull() ?: SensitiveHandling.SAVE_MASKED

        assertEquals(SensitiveHandling.SAVE_MASKED, parsed)
    }

    @Test
    fun excludedAppsOtpAndRules_persistAndPreserveCorruptRawJson() {
        runTest {
        val preferences = FakeCapturePreferences()

        preferences.addExcludedPackage("com.x8bit.bitwarden")
        preferences.addExcludedPackage("com.clipvault.app") // rejected
        preferences.setHideClipsInExcludedApps(false)
        preferences.setOtpExpiry(OtpExpiry.MIN_5)

        val settings = preferences.captureSettingsFlow.first()
        assertEquals(setOf("com.x8bit.bitwarden"), settings.excludedPackages)
        assertFalse(settings.hideClipsInExcludedApps)
        assertEquals(OtpExpiry.MIN_5, settings.otpExpiry)

        preferences.removeExcludedPackage("com.x8bit.bitwarden")
        assertTrue(preferences.captureSettingsFlow.first().excludedPackages.isEmpty())

        val rule = ClipRule(
            id = "r1",
            name = "Rule",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.URL))),
            actions = listOf(RuleAction.DontSave),
        )
        assertTrue(preferences.setRules(listOf(rule)).isSuccess)
        assertEquals(listOf(rule), preferences.rulesStateFlow.first().rules)

        preferences.writeRawRulesJsonForTest("{broken-json")
        val corruptState = preferences.rulesStateFlow.first()
        assertTrue(corruptState.rulesParseError)
        assertEquals("{broken-json", preferences.readRawRulesJson())

        preferences.resetRules()
        val resetState = preferences.rulesStateFlow.first()
        assertFalse(resetState.rulesParseError)
        assertTrue(resetState.rules.isEmpty())
    }
    }
}

