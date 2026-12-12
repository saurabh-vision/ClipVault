package com.clipvault.app.features.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.clipvault.app.R
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.KeyHeight
import com.clipvault.app.data.local.KeyboardMode
import com.clipvault.app.data.local.KeyboardSettings
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.ui.components.BannerTone
import com.clipvault.app.ui.components.InfoBanner
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.components.SectionHeader
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.flow.Flow

@Composable
@Suppress("LongMethod", "LongParameterList")
fun SettingsKeyboardCaptureScreen(
    keyboardStatus: KeyboardStatus,
    keyboardSettings: KeyboardSettings,
    captureSettings: CaptureSettings,
    resetEvents: Flow<SettingsCategory>?,
    onBackClick: () -> Unit,
    onEnableKeyboardClick: () -> Unit,
    onSwitchKeyboardClick: () -> Unit,
    onOngoingNotificationChange: (Boolean) -> Unit,
    onAutoCaptureEnabledChange: (Boolean) -> Unit,
    onPauseCaptureFor: (Long) -> Unit,
    onPauseCaptureIndefinitely: () -> Unit,
    onResumeCapture: () -> Unit,
    onKeyboardModeChange: (KeyboardMode) -> Unit,
    onKeyHeightChange: (KeyHeight) -> Unit,
    onNumberRowChange: (Boolean) -> Unit,
    onKeyPreviewsChange: (Boolean) -> Unit,
    onAutoCapitalizeChange: (Boolean) -> Unit,
    onDoubleSpacePeriodChange: (Boolean) -> Unit,
    onKeyboardHapticsChange: (Boolean) -> Unit,
    onKeyboardSoundChange: (Boolean) -> Unit,
    onNavigateToExcludedApps: () -> Unit,
    onHideClipsInExcludedAppsChange: (Boolean) -> Unit,
    onSensitiveHandlingChange: (SensitiveHandling) -> Unit,
    onSaveSystemSensitiveChange: (Boolean) -> Unit,
    onSkipIncognitoFieldsChange: (Boolean) -> Unit,
    onShowSavedIndicatorChange: (Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onUndoReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showModeDialog by remember { mutableStateOf(false) }
    var showHeightDialog by remember { mutableStateOf(false) }
    var showPauseDialog by remember { mutableStateOf(false) }
    var showSensitiveDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onOngoingNotificationChange(true)
    }

    SettingsResetSnackbarEffect(
        targetCategory = SettingsCategory.KEYBOARD_CAPTURE,
        resetEvents = resetEvents,
        snackbarHostState = snackbarHostState,
        onUndo = onUndoReset,
    )

    ScreenScaffold(
        title = stringResource(R.string.settings_cat_keyboard_title),
        onBackClick = onBackClick,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            InfoBanner(
                message = stringResource(R.string.settings_auto_save_explain_card),
                tone = BannerTone.INFO,
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
            )

            SectionHeader(title = stringResource(R.string.settings_section_auto_save))
            val kbStatusLabel = when (keyboardStatus) {
                KeyboardStatus.ACTIVE -> stringResource(R.string.settings_health_ok)
                KeyboardStatus.ENABLED_NOT_SELECTED -> stringResource(R.string.keyboard_status_enabled_not_selected)
                KeyboardStatus.NOT_ENABLED -> stringResource(R.string.settings_health_needs_setup)
            }
            SettingRowItem(
                icon = Icons.Default.Keyboard,
                title = stringResource(R.string.keyboard_status_title),
                helperText = stringResource(R.string.settings_auto_save_explain_short),
                currentValue = kbStatusLabel,
                onClick = {
                    if (keyboardStatus == KeyboardStatus.NOT_ENABLED) {
                        onEnableKeyboardClick()
                    } else {
                        onSwitchKeyboardClick()
                    }
                },
            )
            SettingRowItem(
                icon = Icons.Default.Notifications,
                title = stringResource(R.string.settings_ongoing_notif_title),
                helperText = stringResource(R.string.settings_ongoing_notif_desc),
                trailing = {
                    Switch(
                        checked = captureSettings.ongoingNotificationEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    onOngoingNotificationChange(true)
                                } else {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                onOngoingNotificationChange(enabled)
                            }
                        },
                    )
                },
                onClick = { onOngoingNotificationChange(!captureSettings.ongoingNotificationEnabled) },
            )
            SettingRowItem(
                icon = Icons.Default.PlayArrow,
                title = stringResource(R.string.settings_auto_save_title),
                helperText = stringResource(R.string.settings_auto_save_desc),
                isRecommended = true,
                trailing = {
                    Switch(
                        checked = captureSettings.autoCaptureEnabled,
                        onCheckedChange = onAutoCaptureEnabledChange,
                    )
                },
                onClick = { onAutoCaptureEnabledChange(!captureSettings.autoCaptureEnabled) },
            )
            val isPaused = captureSettings.isPaused(System.currentTimeMillis())
            SettingRowItem(
                icon = Icons.Default.PauseCircle,
                title = stringResource(R.string.settings_auto_save_status_title),
                helperText = stringResource(
                    if (isPaused) R.string.action_resume_capture else R.string.settings_auto_save_status_active,
                ),
                onClick = { if (isPaused) onResumeCapture() else showPauseDialog = true },
            )

            SectionHeader(title = stringResource(R.string.settings_section_keyboard))
            SettingRowItem(
                icon = Icons.Default.ViewAgenda,
                title = stringResource(R.string.settings_keyboard_mode_title),
                helperText = stringResource(R.string.settings_keyboard_mode_helper),
                isRecommended = keyboardSettings.mode == KeyboardMode.FULL,
                currentValue = stringResource(
                    if (keyboardSettings.mode == KeyboardMode.FULL) {
                        R.string.keyboard_mode_full
                    } else {
                        R.string.keyboard_mode_clips_only
                    },
                ),
                onClick = { showModeDialog = true },
            )
            if (keyboardSettings.mode == KeyboardMode.FULL) {
                SettingRowItem(
                    icon = Icons.Default.Height,
                    title = stringResource(R.string.settings_key_height_title),
                    helperText = stringResource(R.string.settings_key_height_helper),
                    currentValue = when (keyboardSettings.keyHeight) {
                        KeyHeight.SMALL -> stringResource(R.string.key_height_small)
                        KeyHeight.MEDIUM -> stringResource(R.string.key_height_medium)
                        KeyHeight.LARGE -> stringResource(R.string.key_height_large)
                    },
                    onClick = { showHeightDialog = true },
                )
                SettingRowItem(
                    icon = Icons.Default.Numbers,
                    title = stringResource(R.string.settings_number_row_title),
                    helperText = stringResource(R.string.settings_number_row_desc),
                    trailing = { Switch(checked = keyboardSettings.numberRowEnabled, onCheckedChange = onNumberRowChange) },
                    onClick = { onNumberRowChange(!keyboardSettings.numberRowEnabled) },
                )
                SettingRowItem(
                    icon = Icons.Default.TouchApp,
                    title = stringResource(R.string.settings_key_previews_title),
                    helperText = stringResource(R.string.settings_key_previews_desc),
                    trailing = { Switch(checked = keyboardSettings.keyPreviewsEnabled, onCheckedChange = onKeyPreviewsChange) },
                    onClick = { onKeyPreviewsChange(!keyboardSettings.keyPreviewsEnabled) },
                )
                SettingRowItem(
                    icon = Icons.Default.TextFields,
                    title = stringResource(R.string.settings_auto_capitalize_title),
                    helperText = stringResource(R.string.settings_auto_capitalize_desc),
                    trailing = { Switch(checked = keyboardSettings.autoCapitalizeEnabled, onCheckedChange = onAutoCapitalizeChange) },
                    onClick = { onAutoCapitalizeChange(!keyboardSettings.autoCapitalizeEnabled) },
                )
                SettingRowItem(
                    icon = Icons.Default.SpaceBar,
                    title = stringResource(R.string.settings_double_space_period_title),
                    helperText = stringResource(R.string.settings_double_space_period_desc),
                    trailing = { Switch(checked = keyboardSettings.doubleSpacePeriodEnabled, onCheckedChange = onDoubleSpacePeriodChange) },
                    onClick = { onDoubleSpacePeriodChange(!keyboardSettings.doubleSpacePeriodEnabled) },
                )
            }
            SettingRowItem(
                icon = Icons.Default.Vibration,
                title = stringResource(R.string.settings_keyboard_haptics_title),
                helperText = stringResource(R.string.settings_keyboard_haptics_desc),
                trailing = { Switch(checked = keyboardSettings.hapticsEnabled, onCheckedChange = onKeyboardHapticsChange) },
                onClick = { onKeyboardHapticsChange(!keyboardSettings.hapticsEnabled) },
            )
            SettingRowItem(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                title = stringResource(R.string.settings_keyboard_sound_title),
                helperText = stringResource(R.string.settings_keyboard_sound_desc),
                trailing = { Switch(checked = keyboardSettings.soundEnabled, onCheckedChange = onKeyboardSoundChange) },
                onClick = { onKeyboardSoundChange(!keyboardSettings.soundEnabled) },
            )

            SectionHeader(title = stringResource(R.string.settings_excluded_apps_title))
            SettingRowItem(
                icon = Icons.Default.Block,
                title = stringResource(R.string.settings_excluded_apps_title),
                helperText = stringResource(R.string.settings_excluded_apps_desc),
                currentValue = pluralStringResource(
                    R.plurals.settings_excluded_apps_count,
                    captureSettings.excludedPackages.size,
                    captureSettings.excludedPackages.size,
                ),
                onClick = onNavigateToExcludedApps,
            )
            SettingRowItem(
                icon = Icons.Default.VisibilityOff,
                title = stringResource(R.string.settings_hide_clips_excluded_title),
                helperText = stringResource(R.string.settings_hide_clips_excluded_desc),
                isRecommended = true,
                trailing = { Switch(checked = captureSettings.hideClipsInExcludedApps, onCheckedChange = onHideClipsInExcludedAppsChange) },
                onClick = { onHideClipsInExcludedAppsChange(!captureSettings.hideClipsInExcludedApps) },
            )
            SettingRowItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.settings_sensitive_handling_title),
                helperText = stringResource(R.string.settings_sensitive_handling_helper),
                isRecommended = captureSettings.sensitiveHandling == SensitiveHandling.SAVE_MASKED,
                currentValue = stringResource(
                    if (captureSettings.sensitiveHandling == SensitiveHandling.SAVE_MASKED) {
                        R.string.settings_sensitive_handling_mask
                    } else {
                        R.string.settings_sensitive_handling_dont_save
                    },
                ),
                onClick = { showSensitiveDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.Shield,
                title = stringResource(R.string.settings_save_system_sensitive_title),
                helperText = stringResource(R.string.settings_save_system_sensitive_desc),
                trailing = { Switch(checked = captureSettings.saveSystemSensitive, onCheckedChange = onSaveSystemSensitiveChange) },
                onClick = { onSaveSystemSensitiveChange(!captureSettings.saveSystemSensitive) },
            )
            SettingRowItem(
                icon = Icons.AutoMirrored.Filled.Rule,
                title = stringResource(R.string.settings_skip_incognito_title),
                helperText = stringResource(R.string.settings_skip_incognito_desc),
                isRecommended = true,
                trailing = { Switch(checked = captureSettings.skipIncognitoFields, onCheckedChange = onSkipIncognitoFieldsChange) },
                onClick = { onSkipIncognitoFieldsChange(!captureSettings.skipIncognitoFields) },
            )
            SettingRowItem(
                icon = Icons.Default.Visibility,
                title = stringResource(R.string.settings_show_saved_indicator_title),
                helperText = stringResource(R.string.settings_show_saved_indicator_desc),
                trailing = { Switch(checked = captureSettings.showSavedIndicator, onCheckedChange = onShowSavedIndicatorChange) },
                onClick = { onShowSavedIndicatorChange(!captureSettings.showSavedIndicator) },
            )

            ResetToDefaultsButton(onClick = { showResetConfirm = true })
        }
    }

    if (showModeDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_keyboard_mode_title),
            options = listOf(
                RadioDialogOption(KeyboardMode.FULL, stringResource(R.string.keyboard_mode_full)),
                RadioDialogOption(KeyboardMode.CLIPS_ONLY, stringResource(R.string.keyboard_mode_clips_only)),
            ),
            selected = keyboardSettings.mode,
            onSelect = { onKeyboardModeChange(it); showModeDialog = false },
            onDismiss = { showModeDialog = false },
        )
    }
    if (showHeightDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_key_height_title),
            options = listOf(
                RadioDialogOption(KeyHeight.SMALL, stringResource(R.string.key_height_small)),
                RadioDialogOption(KeyHeight.MEDIUM, stringResource(R.string.key_height_medium)),
                RadioDialogOption(KeyHeight.LARGE, stringResource(R.string.key_height_large)),
            ),
            selected = keyboardSettings.keyHeight,
            onSelect = { onKeyHeightChange(it); showHeightDialog = false },
            onDismiss = { showHeightDialog = false },
        )
    }
    if (showPauseDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.dialog_pause_capture_title),
            options = listOf(
                RadioDialogOption(15 * 60 * 1000L, stringResource(R.string.pause_capture_15m)),
                RadioDialogOption(60 * 60 * 1000L, stringResource(R.string.pause_capture_1h)),
                RadioDialogOption(-1L, stringResource(R.string.pause_capture_indefinitely)),
            ),
            selected = 0L,
            onSelect = { duration ->
                showPauseDialog = false
                if (duration < 0L) onPauseCaptureIndefinitely() else onPauseCaptureFor(duration)
            },
            onDismiss = { showPauseDialog = false },
        )
    }
    if (showSensitiveDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_sensitive_handling_title),
            options = listOf(
                RadioDialogOption(SensitiveHandling.SAVE_MASKED, stringResource(R.string.settings_sensitive_handling_mask)),
                RadioDialogOption(SensitiveHandling.DONT_SAVE, stringResource(R.string.settings_sensitive_handling_dont_save)),
            ),
            selected = captureSettings.sensitiveHandling,
            onSelect = { onSensitiveHandlingChange(it); showSensitiveDialog = false },
            onDismiss = { showSensitiveDialog = false },
        )
    }
    if (showResetConfirm) {
        ResetDefaultsConfirmDialog(
            onConfirm = { showResetConfirm = false; onResetDefaults() },
            onDismiss = { showResetConfirm = false },
        )
    }
}
