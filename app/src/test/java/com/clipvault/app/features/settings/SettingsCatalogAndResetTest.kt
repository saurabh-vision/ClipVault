package com.clipvault.app.features.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.BackupPreferences
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeKeyboardPreferences
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.KeyHeight
import com.clipvault.app.data.local.KeyboardMode
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.data.local.ThemePreferencesDataStore
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsCatalogAndResetTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun catalog_everyEntryAppearsInExactlyOneCategoryWithUniqueId() {
        val ids = SettingsCatalog.allEntries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)

        val mappedCount = SettingsCategory.entries.sumOf { cat ->
            SettingsCatalog.entriesForCategory(cat).size
        }
        assertEquals(SettingsCatalog.allEntries.size, mappedCount)
        SettingsCategory.entries.forEach { cat ->
            assertTrue(SettingsCatalog.entriesForCategory(cat).isNotEmpty())
        }
    }

    @Test
    fun search_matchesCaseInsensitiveInEnglishAndHindi() {
        val enMap = mapOf(
            R.string.settings_theme_title to "Theme",
            R.string.settings_theme_subtitle to "Light, dark, and accent colors",
        )
        val hiMap = mapOf(
            R.string.settings_theme_title to "थीम",
            R.string.settings_theme_subtitle to "हल्का, गहरा और रंग",
        )

        val enHits = SettingsCatalog.search("theme") { enMap[it] ?: "" }
        assertEquals(1, enHits.size)
        assertEquals("theme", enHits[0].id)

        val hiHits = SettingsCatalog.search("थीम") { hiMap[it] ?: "" }
        assertEquals(1, hiHits.size)
        assertEquals("theme", hiHits[0].id)
    }

    @Test
    fun healthEvaluator_mapsKeyboardTileBackupVaultAndNotificationStatuses() {
        val now = 100L * 24 * 60 * 60 * 1000L
        val summary = SettingsHealthEvaluator.evaluate(
            keyboardStatus = KeyboardStatus.ENABLED_NOT_SELECTED,
            isTileConfirmed = false,
            lastBackupTimestampMs = now - BackupPreferences.THIRTY_DAYS_MS - 1L,
            nowMs = now,
            lockState = LockState.SetupRequired,
            ongoingNotificationEnabled = true,
            hasNotificationPermission = false,
        )

        assertEquals(HealthTone.WARNING, summary.keyboardTone)
        assertEquals(HealthTone.WARNING, summary.tileTone)
        assertEquals(HealthTone.WARNING, summary.backupTone)
        assertEquals(HealthTone.WARNING, summary.vaultTone)
        assertEquals(HealthTone.ACTION_NEEDED, summary.notificationTone)

        val healthy = SettingsHealthEvaluator.evaluate(
            keyboardStatus = KeyboardStatus.ACTIVE,
            isTileConfirmed = true,
            lastBackupTimestampMs = now - 1000L,
            nowMs = now,
            lockState = LockState.Locked,
            ongoingNotificationEnabled = false,
            hasNotificationPermission = false,
        )
        assertEquals(HealthTone.GOOD, healthy.keyboardTone)
        assertEquals(HealthTone.GOOD, healthy.tileTone)
        assertEquals(HealthTone.GOOD, healthy.backupTone)
        assertEquals(HealthTone.GOOD, healthy.vaultTone)
        assertNull(healthy.notificationTone)
    }

    @Test
    fun resetUseCase_resetsOnlyIntendedSubScreenKeysAndSupportsUndo() = runTest {
        val kbPrefs = FakeKeyboardPreferences()
        val capPrefs = FakeCapturePreferences()
        val secPrefs = FakeSecurityPreferences()
        val retPrefs = FakeRetentionPreferences()
        val themeDs = ThemePreferencesDataStore(
            PreferenceDataStoreFactory.create(scope = backgroundScope) {
                tempFolder.newFile("theme_test.preferences_pb")
            },
        )

        // Mutate every group away from defaults
        kbPrefs.setKeyboardMode(KeyboardMode.CLIPS_ONLY)
        kbPrefs.setKeyHeight(KeyHeight.LARGE)
        capPrefs.setAutoCaptureEnabled(false)
        themeDs.setThemeMode(ThemeMode.DARK)
        themeDs.setAccentSource(AccentSource.ROSE)
        secPrefs.setAutoLockTimeout(AutoLockTimeout.MIN_15)
        secPrefs.setClearDelay(ClearDelay.MIN_2)
        retPrefs.setHistoryRetention(HistoryRetention.DAYS_30)
        retPrefs.setTrashRetention(TrashRetention.DAYS_7)

        val useCase = SettingsResetUseCase(
            keyboardPreferences = kbPrefs,
            capturePreferences = capPrefs,
            themePreferences = themeDs,
            securityPreferences = secPrefs,
            retentionPreferences = retPrefs,
        )

        // Reset only Keyboard & Capture
        val kbSnap = useCase.resetKeyboardAndCapture()
        assertEquals(KeyboardMode.FULL, kbPrefs.keyboardSettingsFlow.first().mode)
        assertTrue(capPrefs.captureSettingsFlow.first().autoCaptureEnabled)
        // Other categories untouched
        assertEquals(ThemeMode.DARK, themeDs.themeSettingsFlow.first().mode)
        assertEquals(AutoLockTimeout.MIN_15, secPrefs.securitySettingsFlow.first().autoLockTimeout)
        assertEquals(HistoryRetention.DAYS_30, retPrefs.retentionSettingsFlow.first().historyRetention)

        // Undo restores previous Keyboard & Capture
        useCase.restoreKeyboardAndCapture(kbSnap)
        assertEquals(KeyboardMode.CLIPS_ONLY, kbPrefs.keyboardSettingsFlow.first().mode)

        // Reset only Data & Storage
        useCase.resetDataAndStorage()
        assertEquals(HistoryRetention.DEFAULT, retPrefs.retentionSettingsFlow.first().historyRetention)
        assertEquals(TrashRetention.DEFAULT, retPrefs.retentionSettingsFlow.first().trashRetention)
        assertEquals(ThemeMode.DARK, themeDs.themeSettingsFlow.first().mode)
    }
}
