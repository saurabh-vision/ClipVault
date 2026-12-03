package com.clipvault.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.clipvault.app.data.local.ThemePreferencesDataStore
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import com.clipvault.app.ui.theme.defaultAccentSource
import com.clipvault.app.ui.theme.resolveEffectiveAccent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ThemePreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private fun createTestDataStore(): ThemePreferencesDataStore {
        val testFile = tempFolder.newFile("test_theme_preferences.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile },
        )
        return ThemePreferencesDataStore(dataStore)
    }

    @Test
    fun defaultSettings_emitsExpectedValues() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.themeSettingsFlow.test {
            val initial = awaitItem()
            assertEquals(ThemeMode.SYSTEM, initial.mode)
            assertEquals(defaultAccentSource(), initial.accent)
            assertFalse(initial.amoledBlack)
            assertFalse(initial.highContrast)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun writeAndReadSettings_roundTripSucceeds() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.themeSettingsFlow.test {
            awaitItem() // Consume initial emission

            store.setThemeMode(ThemeMode.DARK)
            val updatedMode = awaitItem()
            assertEquals(ThemeMode.DARK, updatedMode.mode)

            store.setAccentSource(AccentSource.TEAL)
            val updatedAccent = awaitItem()
            assertEquals(AccentSource.TEAL, updatedAccent.accent)

            store.setAmoledBlack(true)
            val updatedAmoled = awaitItem()
            assertTrue(updatedAmoled.amoledBlack)

            store.setHighContrast(true)
            val updatedHighContrast = awaitItem()
            assertTrue(updatedHighContrast.highContrast)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun corruptedSettings_fallsBackToSafeDefaultsWithoutCrashing() {
        runTest(testDispatcher) {
        val testFile = tempFolder.newFile("corrupted_theme_preferences.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile },
        )

        // Inject invalid enum strings directly into the DataStore
        dataStore.edit { preferences ->
            preferences[stringPreferencesKey("theme_mode")] = "NON_EXISTENT_MODE"
            preferences[stringPreferencesKey("accent_source")] = "INVALID_ACCENT_XYZ"
        }

        val store = ThemePreferencesDataStore(dataStore)
        store.themeSettingsFlow.test {
            val fallback = awaitItem()
            // Unknown values must fall back safely to defaults and never throw
            assertEquals(ThemeMode.SYSTEM, fallback.mode)
            assertEquals(defaultAccentSource(), fallback.accent)
            assertFalse(fallback.amoledBlack)
            assertFalse(fallback.highContrast)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun resolveEffectiveAccent_dynamicOnOldSdk_fallsBackToClassicBlue() {
        val resultOnSdk28 = resolveEffectiveAccent(AccentSource.DYNAMIC, sdkInt = 28)
        assertEquals(AccentSource.CLASSIC_BLUE, resultOnSdk28)

        val resultOnSdk30 = resolveEffectiveAccent(AccentSource.DYNAMIC, sdkInt = 30)
        assertEquals(AccentSource.CLASSIC_BLUE, resultOnSdk30)
    }

    @Test
    fun resolveEffectiveAccent_dynamicOnAndroid12Plus_remainsDynamic() {
        val resultOnSdk31 = resolveEffectiveAccent(AccentSource.DYNAMIC, sdkInt = 31)
        assertEquals(AccentSource.DYNAMIC, resultOnSdk31)

        val resultOnSdk35 = resolveEffectiveAccent(AccentSource.DYNAMIC, sdkInt = 35)
        assertEquals(AccentSource.DYNAMIC, resultOnSdk35)
    }

    @Test
    fun resolveEffectiveAccent_staticAccents_remainUnchangedOnAnySdk() {
        val accents = listOf(
            AccentSource.CLASSIC_BLUE,
            AccentSource.TEAL,
            AccentSource.PURPLE,
            AccentSource.ORANGE,
            AccentSource.GREEN,
            AccentSource.ROSE,
        )

        for (accent in accents) {
            assertEquals(accent, resolveEffectiveAccent(accent, sdkInt = 26))
            assertEquals(accent, resolveEffectiveAccent(accent, sdkInt = 35))
        }
    }

    @Test
    fun defaultAccentSource_matchesPlatformCapability() {
        assertEquals(AccentSource.CLASSIC_BLUE, defaultAccentSource(sdkInt = 30))
        assertEquals(AccentSource.CLASSIC_BLUE, defaultAccentSource(sdkInt = 31))
    }
}

