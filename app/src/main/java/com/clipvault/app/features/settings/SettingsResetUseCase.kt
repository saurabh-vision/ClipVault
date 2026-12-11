package com.clipvault.app.features.settings

import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.KeyboardPreferences
import com.clipvault.app.data.local.KeyboardSettings
import com.clipvault.app.data.local.RetentionPreferences
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.data.local.ThemePreferencesDataStore
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.ui.theme.ThemeSettings
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Per-sub-screen preference resetter with snapshot/undo support.
 * Only modifies preference keys belonging to the target sub-screen; never touches clips, vault, templates, or backups.
 */
class SettingsResetUseCase @Inject constructor(
    private val keyboardPreferences: KeyboardPreferences,
    private val capturePreferences: CapturePreferences,
    private val themePreferences: ThemePreferencesDataStore,
    private val securityPreferences: SecurityPreferences,
    private val retentionPreferences: RetentionPreferences,
) {
    data class KeyboardCaptureSnapshot(
        val keyboard: KeyboardSettings,
        val capture: CaptureSettings,
    )

    suspend fun resetKeyboardAndCapture(): KeyboardCaptureSnapshot {
        val prevKeyboard = keyboardPreferences.keyboardSettingsFlow.first()
        val prevCapture = capturePreferences.captureSettingsFlow.first()
        val defaultsKb = KeyboardSettings()
        keyboardPreferences.setKeyboardMode(defaultsKb.mode)
        keyboardPreferences.setHapticsEnabled(defaultsKb.hapticsEnabled)
        keyboardPreferences.setSoundEnabled(defaultsKb.soundEnabled)
        keyboardPreferences.setKeyPreviewsEnabled(defaultsKb.keyPreviewsEnabled)
        keyboardPreferences.setAutoCapitalizeEnabled(defaultsKb.autoCapitalizeEnabled)
        keyboardPreferences.setNumberRowEnabled(defaultsKb.numberRowEnabled)
        keyboardPreferences.setDoubleSpacePeriodEnabled(defaultsKb.doubleSpacePeriodEnabled)
        keyboardPreferences.setKeyHeight(defaultsKb.keyHeight)

        val defaultsCap = CaptureSettings()
        capturePreferences.setAutoCaptureEnabled(defaultsCap.autoCaptureEnabled)
        capturePreferences.setOngoingNotificationEnabled(defaultsCap.ongoingNotificationEnabled)
        capturePreferences.setSaveSystemSensitive(defaultsCap.saveSystemSensitive)
        capturePreferences.setSkipIncognitoFields(defaultsCap.skipIncognitoFields)
        capturePreferences.setSensitiveHandling(defaultsCap.sensitiveHandling)
        capturePreferences.setShowSavedIndicator(defaultsCap.showSavedIndicator)
        capturePreferences.setHideClipsInExcludedApps(defaultsCap.hideClipsInExcludedApps)
        return KeyboardCaptureSnapshot(prevKeyboard, prevCapture)
    }

    suspend fun restoreKeyboardAndCapture(snapshot: KeyboardCaptureSnapshot) {
        keyboardPreferences.setKeyboardMode(snapshot.keyboard.mode)
        keyboardPreferences.setHapticsEnabled(snapshot.keyboard.hapticsEnabled)
        keyboardPreferences.setSoundEnabled(snapshot.keyboard.soundEnabled)
        keyboardPreferences.setKeyPreviewsEnabled(snapshot.keyboard.keyPreviewsEnabled)
        keyboardPreferences.setAutoCapitalizeEnabled(snapshot.keyboard.autoCapitalizeEnabled)
        keyboardPreferences.setNumberRowEnabled(snapshot.keyboard.numberRowEnabled)
        keyboardPreferences.setDoubleSpacePeriodEnabled(snapshot.keyboard.doubleSpacePeriodEnabled)
        keyboardPreferences.setKeyHeight(snapshot.keyboard.keyHeight)

        capturePreferences.setAutoCaptureEnabled(snapshot.capture.autoCaptureEnabled)
        capturePreferences.setOngoingNotificationEnabled(snapshot.capture.ongoingNotificationEnabled)
        capturePreferences.setSaveSystemSensitive(snapshot.capture.saveSystemSensitive)
        capturePreferences.setSkipIncognitoFields(snapshot.capture.skipIncognitoFields)
        capturePreferences.setSensitiveHandling(snapshot.capture.sensitiveHandling)
        capturePreferences.setShowSavedIndicator(snapshot.capture.showSavedIndicator)
        capturePreferences.setHideClipsInExcludedApps(snapshot.capture.hideClipsInExcludedApps)
    }

    suspend fun resetLookAndLanguage(): ThemeSettings {
        val prev = themePreferences.themeSettingsFlow.first()
        val defaults = ThemeSettings()
        themePreferences.setThemeMode(defaults.mode)
        themePreferences.setAccentSource(defaults.accent)
        themePreferences.setAmoledBlack(defaults.amoledBlack)
        themePreferences.setHighContrast(defaults.highContrast)
        return prev
    }

    suspend fun restoreLookAndLanguage(snapshot: ThemeSettings) {
        themePreferences.setThemeMode(snapshot.mode)
        themePreferences.setAccentSource(snapshot.accent)
        themePreferences.setAmoledBlack(snapshot.amoledBlack)
        themePreferences.setHighContrast(snapshot.highContrast)
    }

    suspend fun resetPrivacyAndSecurity(): SecuritySettings {
        val prev = securityPreferences.securitySettingsFlow.first()
        securityPreferences.setAutoLockTimeout(AutoLockTimeout.DEFAULT)
        securityPreferences.setLockOnScreenOff(true)
        securityPreferences.setBlockScreenshotsGlobally(false)
        securityPreferences.setClearDelay(ClearDelay.DEFAULT)
        securityPreferences.setClearOnLock(false)
        securityPreferences.setApplyToSensitiveClips(true)
        return prev
    }

    suspend fun restorePrivacyAndSecurity(snapshot: SecuritySettings) {
        securityPreferences.setAutoLockTimeout(snapshot.autoLockTimeout)
        securityPreferences.setLockOnScreenOff(snapshot.lockOnScreenOff)
        securityPreferences.setBlockScreenshotsGlobally(snapshot.blockScreenshotsGlobally)
        securityPreferences.setClearDelay(snapshot.clearDelay)
        securityPreferences.setClearOnLock(snapshot.clearOnLock)
        securityPreferences.setApplyToSensitiveClips(snapshot.applyToSensitiveClips)
    }

    suspend fun resetDataAndStorage(): RetentionSettings {
        val prev = retentionPreferences.retentionSettingsFlow.first()
        retentionPreferences.setHistoryRetention(HistoryRetention.DEFAULT)
        retentionPreferences.setTrashRetention(TrashRetention.DEFAULT)
        retentionPreferences.setAutoDeleteExpired(true)
        return prev
    }

    suspend fun restoreDataAndStorage(snapshot: RetentionSettings) {
        retentionPreferences.setHistoryRetention(snapshot.historyRetention)
        retentionPreferences.setTrashRetention(snapshot.trashRetention)
        retentionPreferences.setAutoDeleteExpired(snapshot.autoDeleteExpired)
    }
}
