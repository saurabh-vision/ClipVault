package com.clipvault.app.features.settings

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.launchSafely
import com.clipvault.app.ui.navigation.NavDestination
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import kotlinx.coroutines.launch

@Composable
private fun sharedSettingsViewModel(
    navController: NavHostController,
    backStackEntry: NavBackStackEntry,
): SettingsViewModel {
    val parentEntry = remember(backStackEntry) {
        runCatching { navController.getBackStackEntry(NavDestination.Settings) }.getOrNull() ?: backStackEntry
    }
    return hiltViewModel(parentEntry)
}

@Suppress("LongMethod", "LongParameterList")
fun NavGraphBuilder.settingsSubScreensGraph(
    navController: NavHostController,
    themeSettings: ThemeSettings,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentSource) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
) {
    composable<NavDestination.SettingsKeyboardCapture> { entry ->
        val vm = sharedSettingsViewModel(navController, entry)
        val context = LocalContext.current
        val keyboardStatus by vm.keyboardStatus.collectAsStateWithLifecycle()
        val keyboardSettings by vm.keyboardSettings.collectAsStateWithLifecycle()
        val captureSettings by vm.captureSettings.collectAsStateWithLifecycle()
        SettingsKeyboardCaptureScreen(
            keyboardStatus = keyboardStatus,
            keyboardSettings = keyboardSettings,
            captureSettings = captureSettings,
            resetEvents = vm.resetEvents,
            onBackClick = { navController.popBackStack() },
            onEnableKeyboardClick = { context.launchSafely(vm.createKeyboardSettingsIntent()) },
            onSwitchKeyboardClick = vm::showKeyboardPicker,
            onOngoingNotificationChange = vm::setOngoingNotificationEnabled,
            onAutoCaptureEnabledChange = vm::setAutoCaptureEnabled,
            onPauseCaptureFor = vm::pauseCaptureFor,
            onPauseCaptureIndefinitely = vm::pauseCaptureIndefinitely,
            onResumeCapture = vm::resumeCapture,
            onKeyboardModeChange = vm::setKeyboardMode,
            onKeyHeightChange = vm::setKeyHeight,
            onNumberRowChange = vm::setNumberRowEnabled,
            onKeyPreviewsChange = vm::setKeyPreviewsEnabled,
            onAutoCapitalizeChange = vm::setAutoCapitalizeEnabled,
            onDoubleSpacePeriodChange = vm::setDoubleSpacePeriodEnabled,
            onKeyboardHapticsChange = vm::setKeyboardHaptics,
            onKeyboardSoundChange = vm::setKeyboardSound,
            onNavigateToExcludedApps = { navController.navigate(NavDestination.ExcludedApps) },
            onHideClipsInExcludedAppsChange = vm::setHideClipsInExcludedApps,
            onSensitiveHandlingChange = vm::setSensitiveHandling,
            onSaveSystemSensitiveChange = vm::setSaveSystemSensitive,
            onSkipIncognitoFieldsChange = vm::setSkipIncognitoFields,
            onShowSavedIndicatorChange = vm::setShowSavedIndicator,
            onResetDefaults = { vm.resetCategory(SettingsCategory.KEYBOARD_CAPTURE) },
            onUndoReset = vm::undoLastReset,
        )
    }

    composable<NavDestination.SettingsLookLanguage> { entry ->
        val vm = sharedSettingsViewModel(navController, entry)
        SettingsLookLanguageScreen(
            themeSettings = themeSettings,
            resetEvents = vm.resetEvents,
            onBackClick = { navController.popBackStack() },
            onModeChange = onModeChange,
            onAccentChange = onAccentChange,
            onAmoledChange = onAmoledChange,
            onHighContrastChange = onHighContrastChange,
            onResetDefaults = { vm.resetCategory(SettingsCategory.LOOK_LANGUAGE) },
            onUndoReset = vm::undoLastReset,
        )
    }

    composable<NavDestination.SettingsPrivacySecurity> { entry ->
        val vm = sharedSettingsViewModel(navController, entry)
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val securitySettings by vm.securitySettings.collectAsStateWithLifecycle()
        val lockState by vm.lockState.collectAsStateWithLifecycle()
        val isBiometricEnabled by vm.isBiometricEnabled.collectAsStateWithLifecycle()
        SettingsPrivacySecurityScreen(
            securitySettings = securitySettings,
            lockState = lockState,
            isBiometricAvailable = vm.isBiometricAvailable,
            isBiometricEnabled = isBiometricEnabled,
            resetEvents = vm.resetEvents,
            onBackClick = { navController.popBackStack() },
            onAutoLockTimeoutChange = vm::setAutoLockTimeout,
            onLockOnScreenOffChange = vm::setLockOnScreenOff,
            onToggleBiometricUnlock = { activity, enabled ->
                scope.launch {
                    if (enabled) {
                        vm.enableBiometricUnlock(
                            activity = activity,
                            title = context.getString(R.string.vault_unlock_biometric_prompt_title),
                            subtitle = context.getString(R.string.vault_unlock_biometric_prompt_subtitle),
                            negativeButtonText = context.getString(R.string.action_cancel),
                        )
                    } else {
                        vm.disableBiometricUnlock()
                    }
                }
            },
            onChangePassphrase = { current, new, callback ->
                scope.launch {
                    val res = vm.changePassphrase(current, new)
                    callback(res)
                }
            },
            onLockNowClick = vm::lockVaultNow,
            onClearDelayChange = vm::setClearDelay,
            onClearOnLockChange = vm::setClearOnLock,
            onApplyToSensitiveClipsChange = vm::setApplyToSensitiveClips,
            onBlockScreenshotsGloballyChange = vm::setBlockScreenshotsGlobally,
            onNavigateToAboutSecurity = { navController.navigate(NavDestination.SettingsAboutSecurity) },
            onResetDefaults = { vm.resetCategory(SettingsCategory.PRIVACY_SECURITY) },
            onUndoReset = vm::undoLastReset,
        )
    }

    composable<NavDestination.SettingsDataStorage> { entry ->
        val vm = sharedSettingsViewModel(navController, entry)
        val retentionSettings by vm.retentionSettings.collectAsStateWithLifecycle()
        val storageInfo by vm.storageInfo.collectAsStateWithLifecycle()
        val historyPreview by vm.historyPreview.collectAsStateWithLifecycle()
        val isClearingAllData by vm.isClearingAllData.collectAsStateWithLifecycle()
        SettingsDataStorageScreen(
            retentionSettings = retentionSettings,
            storageInfo = storageInfo,
            historyPreview = historyPreview,
            isClearingAllData = isClearingAllData,
            cleanupResultFlow = vm.cleanupResult,
            clearAllDataEvents = vm.clearAllDataEvents,
            resetEvents = vm.resetEvents,
            onBackClick = { navController.popBackStack() },
            onTrashRetentionChange = vm::setTrashRetention,
            onRequestHistoryRetentionChange = vm::requestHistoryRetentionChange,
            onConfirmHistoryRetentionChange = vm::confirmHistoryRetentionChange,
            onDismissHistoryPreview = vm::dismissHistoryPreview,
            onAutoDeleteExpiredChange = vm::setAutoDeleteExpired,
            onEmptyTrash = vm::emptyTrash,
            onRunCleanupNow = vm::runCleanupNow,
            onClearCache = vm::clearCacheOnly,
            onClearRememberedTemplates = vm::clearRememberedTemplateValues,
            onClearHistory = vm::clearClipboardHistory,
            onClearAllData = vm::clearAllData,
            onCreateBackupFirst = { navController.navigate(NavDestination.BackupExport) },
            onDataClearedRestartToOnboarding = {
                navController.navigate(NavDestination.Onboarding(isReplay = false)) {
                    popUpTo(0) { inclusive = true }
                }
            },
            onResetDefaults = { vm.resetCategory(SettingsCategory.DATA_STORAGE) },
            onUndoReset = vm::undoLastReset,
        )
    }

    composable<NavDestination.SettingsBackupRestore> { entry ->
        val vm = sharedSettingsViewModel(navController, entry)
        val lastBackup by vm.lastBackupMetadata.collectAsStateWithLifecycle()
        val shouldShowBanner by vm.shouldShowBackupBanner.collectAsStateWithLifecycle()
        SettingsBackupRestoreScreen(
            lastBackupMetadata = lastBackup,
            shouldShowBackupBanner = shouldShowBanner,
            onBackClick = { navController.popBackStack() },
            onCreateBackupClick = { navController.navigate(NavDestination.BackupExport) },
            onRestoreBackupClick = { navController.navigate(NavDestination.BackupRestore) },
            onVaultImportClick = { navController.navigate(NavDestination.VaultImport) },
        )
    }

    composable<NavDestination.SettingsHelpAbout> {
        SettingsHelpAboutScreen(
            onBackClick = { navController.popBackStack() },
            onRunSetupAgain = { navController.navigate(NavDestination.Onboarding(isReplay = true)) },
            onOpenVerifyAndLicenses = { navController.navigate(NavDestination.Verify) },
            onOpenAboutApp = { navController.navigate(NavDestination.About) },
            onOpenMoreTools = { navController.navigate(NavDestination.More) },
            onOpenSupport = { navController.navigate(NavDestination.Support) },
            onOpenAdvanced = { navController.navigate(NavDestination.SettingsAdvanced) },
        )
    }

    composable<NavDestination.SettingsAboutSecurity> {
        SettingsAboutSecurityScreen(
            onBackClick = { navController.popBackStack() },
        )
    }

    composable<NavDestination.SettingsAdvanced> { entry ->
        val vm = sharedSettingsViewModel(navController, entry)
        val captureSettings by vm.captureSettings.collectAsStateWithLifecycle()
        val toolsSettings by vm.toolsSettings.collectAsStateWithLifecycle()
        val securitySettings by vm.securitySettings.collectAsStateWithLifecycle()
        val healthSettings by vm.healthSettings.collectAsStateWithLifecycle()
        val scanSettings by vm.scanSettings.collectAsStateWithLifecycle()
        val autofillSettings by vm.autofillSettings.collectAsStateWithLifecycle()
        val rulesCount by vm.rulesCount.collectAsStateWithLifecycle()
        SettingsAdvancedScreen(
            captureSettings = captureSettings,
            toolsSettings = toolsSettings,
            securitySettings = securitySettings,
            healthSettings = healthSettings,
            scanSettings = scanSettings,
            autofillSettings = autofillSettings,
            rulesCount = rulesCount,
            onBackClick = { navController.popBackStack() },
            onNavigateToRules = { navController.navigate(NavDestination.Rules) },
            onOtpExpiryChange = vm::setOtpExpiry,
            onShowActionButtonChange = vm::setShowActionButton,
            onStripTrackingOnOpenChange = vm::setStripTrackingOnOpen,
            onWarnLookalikeLinksChange = vm::setWarnLookalikeLinks,
            onShowShareConfirmationChange = vm::setShowShareConfirmation,
            onHideCodesUntilTappedChange = vm::setHideCodesUntilTapped,
            onGroupCodeDigitsChange = vm::setGroupCodeDigits,
            onShowTimeWarningChange = vm::setShowTimeWarning,
            onOldPasswordThresholdChange = vm::setOldPasswordThreshold,
            onSuggestTotpChange = vm::setSuggestTotp,
            onWidgetClipCountChange = vm::setWidgetClipCount,
            onWidgetIncludeFavoritesChange = vm::setWidgetIncludeFavorites,
            onWidgetShowTextChange = vm::setWidgetShowText,
            onAutofillMatchingModeChange = vm::setAutofillMatchingMode,
            onAutofillAllowNonHttpsChange = vm::setAutofillAllowNonHttps,
            onAutofillOfferSaveChange = vm::setAutofillOfferToSave,
            onAutofillShowUnlockChange = vm::setAutofillShowUnlockPrompt,
            onNavigateToAutofillBlocklist = { navController.navigate(NavDestination.AutofillBlocklist) },
            onNavigateToThemePreview = { navController.navigate(NavDestination.ThemePreview) },
        )
    }
}
