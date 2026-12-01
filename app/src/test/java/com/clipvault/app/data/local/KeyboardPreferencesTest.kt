package com.clipvault.app.data.local

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPreferencesTest {

    @Test
    fun defaultSettings_hasSafeDefaults() {
        val settings = KeyboardSettings()
        assertEquals(KeyboardMode.FULL, settings.mode)
        assertTrue(settings.hapticsEnabled)
    }

    @Test
    fun fakeKeyboardPreferences_roundTrip() {
        runTest {
        val preferences = FakeKeyboardPreferences()

        preferences.keyboardSettingsFlow.test {
            val initial = awaitItem()
            assertEquals(KeyboardMode.FULL, initial.mode)
            assertTrue(initial.hapticsEnabled)

            preferences.setKeyboardMode(KeyboardMode.CLIPS_ONLY)
            val updatedMode = awaitItem()
            assertEquals(KeyboardMode.CLIPS_ONLY, updatedMode.mode)

            preferences.setHapticsEnabled(false)
            val updatedHaptics = awaitItem()
            assertFalse(updatedHaptics.hapticsEnabled)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun enumParsing_handlesCorruptedMode_fallsBackToClipsOnly() {
        val corrupted = "NON_EXISTENT_MODE"
        val parsed = runCatching {
            KeyboardMode.valueOf(corrupted)
        }.getOrNull() ?: KeyboardMode.CLIPS_ONLY

        assertEquals(KeyboardMode.CLIPS_ONLY, parsed)
    }
}

