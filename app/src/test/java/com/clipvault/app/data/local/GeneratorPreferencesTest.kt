package com.clipvault.app.data.local

import app.cash.turbine.test
import com.clipvault.app.features.generator.GeneratorMode
import com.clipvault.app.features.generator.PassphraseOptions
import com.clipvault.app.features.generator.PassphraseSeparator
import com.clipvault.app.features.generator.PasswordOptions
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratorPreferencesTest {

    @Test
    fun defaultSettings_hasSafeDefaults() {
        val settings = GeneratorSettings()
        assertEquals(GeneratorMode.PASSWORD, settings.mode)
        assertEquals(PasswordOptions.DEFAULT_LENGTH, settings.passwordOptions.length)
        assertTrue(settings.passwordOptions.includeUppercase)
        assertTrue(settings.passwordOptions.includeLowercase)
        assertTrue(settings.passwordOptions.includeDigits)
        assertTrue(settings.passwordOptions.includeSymbols)
        assertTrue(settings.passwordOptions.excludeAmbiguous)
        assertFalse(settings.passwordOptions.excludeSimilarSymbols)
        assertEquals(0, settings.passwordOptions.minDigits)
        assertEquals(0, settings.passwordOptions.minSymbols)
        assertEquals("", settings.passwordOptions.customExcluded)

        assertEquals(PassphraseOptions.DEFAULT_WORDS, settings.passphraseOptions.wordCount)
        assertEquals(PassphraseSeparator.HYPHEN, settings.passphraseOptions.separator)
        assertFalse(settings.passphraseOptions.capitalize)
        assertFalse(settings.passphraseOptions.includeNumber)
    }

    @Test
    fun fakeGeneratorPreferences_updatesStateAndResets() {
        runTest {
        val prefs = FakeGeneratorPreferences()

        prefs.settingsFlow.test {
            val initial = awaitItem()
            assertEquals(GeneratorMode.PASSWORD, initial.mode)

            prefs.setMode(GeneratorMode.PASSPHRASE)
            val updatedMode = awaitItem()
            assertEquals(GeneratorMode.PASSPHRASE, updatedMode.mode)

            val customPwd = PasswordOptions(
                length = 32,
                includeSymbols = false,
                minDigits = 3,
                customExcluded = "@#",
            )
            prefs.updatePasswordOptions(customPwd)
            val updatedPwd = awaitItem()
            assertEquals(32, updatedPwd.passwordOptions.length)
            assertFalse(updatedPwd.passwordOptions.includeSymbols)
            assertEquals(3, updatedPwd.passwordOptions.minDigits)
            assertEquals("@#", updatedPwd.passwordOptions.customExcluded)

            val customPassphrase = PassphraseOptions(
                wordCount = 7,
                separator = PassphraseSeparator.UNDERSCORE,
                capitalize = true,
                includeNumber = true,
            )
            prefs.updatePassphraseOptions(customPassphrase)
            val updatedPassphrase = awaitItem()
            assertEquals(7, updatedPassphrase.passphraseOptions.wordCount)
            assertEquals(PassphraseSeparator.UNDERSCORE, updatedPassphrase.passphraseOptions.separator)
            assertTrue(updatedPassphrase.passphraseOptions.capitalize)
            assertTrue(updatedPassphrase.passphraseOptions.includeNumber)

            prefs.resetToDefaults()
            val resetSettings = awaitItem()
            assertEquals(GeneratorMode.PASSWORD, resetSettings.mode)
            assertEquals(PasswordOptions.DEFAULT_LENGTH, resetSettings.passwordOptions.length)
            assertEquals(PassphraseOptions.DEFAULT_WORDS, resetSettings.passphraseOptions.wordCount)
        }
    }
    }
}

