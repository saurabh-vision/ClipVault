package com.clipvault.app.features.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Warning
import com.clipvault.app.data.local.BackupMetadata
import com.clipvault.app.features.backup.BackupInfoCard
import com.clipvault.app.features.rules.OtpExpiry
import com.clipvault.app.features.rules.OtpExpiryPickerDialog
import com.clipvault.app.features.rules.formatOtpExpiryLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import android.os.Build
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.fragment.app.FragmentActivity
import com.clipvault.app.BuildConfig
import com.clipvault.app.R
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.LockState
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.KeyHeight
import com.clipvault.app.data.local.KeyboardMode
import com.clipvault.app.data.local.KeyboardSettings
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.features.health.HealthSettings
import com.clipvault.app.features.health.OldPasswordThreshold
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.data.local.ToolsSettings
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.features.clips.MaintenanceResult
import com.clipvault.app.ui.components.ClipVaultTopBar
import com.clipvault.app.ui.components.SectionHeader
import com.clipvault.app.ui.components.SettingsItem
import com.clipvault.app.ui.components.ThemeSettingsSection
import com.clipvault.app.features.clips.ConfirmationDialog
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.components.findActivity
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

/**
 * Settings and feature hub screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList", "LongMethod")
fun SettingsScreen(
    themeSettings: ThemeSettings,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentSource) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onNavigateToGenerator: () -> Unit,
    onNavigateToFolders: () -> Unit,
    onNavigateToStats: () -> Unit,
    onNavigateToScan: () -> Unit,
    onNavigateToSupport: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToVerify: () -> Unit = {},
    onNavigateToThemePreview: () -> Unit,
    onNavigateToOnboarding: () -> Unit = {},
    modifier: Modifier = Modifier,
    retentionSettings: RetentionSettings = RetentionSettings(),
    storageInfo: StorageInfo = StorageInfo(),
    historyPreview: HistoryChangePreview? = null,
    onTrashRetentionChange: (TrashRetention) -> Unit = {},
    onRequestHistoryRetentionChange: (HistoryRetention) -> Unit = {},
    onConfirmHistoryRetentionChange: (HistoryRetention) -> Unit = {},
    onDismissHistoryPreview: () -> Unit = {},
    onAutoDeleteExpiredChange: (Boolean) -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    onRunCleanupNow: () -> Unit = {},
    cleanupResultFlow: SharedFlow<MaintenanceResult>? = null,
    keyboardSettings: KeyboardSettings = KeyboardSettings(),
    keyboardStatus: KeyboardStatus = KeyboardStatus.NOT_ENABLED,
    onKeyboardModeChange: (KeyboardMode) -> Unit = {},
    onKeyboardHapticsChange: (Boolean) -> Unit = {},
    onKeyPreviewsChange: (Boolean) -> Unit = {},
    onAutoCapitalizeChange: (Boolean) -> Unit = {},
    onNumberRowChange: (Boolean) -> Unit = {},
    onDoubleSpacePeriodChange: (Boolean) -> Unit = {},
    onKeyHeightChange: (KeyHeight) -> Unit = {},
    onEnableKeyboardClick: () -> Unit = {},
    onSwitchKeyboardClick: () -> Unit = {},
    onRefreshKeyboardStatus: () -> Unit = {},
    captureSettings: CaptureSettings = CaptureSettings(),
    onAutoCaptureEnabledChange: (Boolean) -> Unit = {},
    onPauseCaptureFor: (Long) -> Unit = {},
    onPauseCaptureIndefinitely: () -> Unit = {},
    onResumeCapture: () -> Unit = {},
    onSaveSystemSensitiveChange: (Boolean) -> Unit = {},
    onSkipIncognitoFieldsChange: (Boolean) -> Unit = {},
    onSensitiveHandlingChange: (SensitiveHandling) -> Unit = {},
    onShowSavedIndicatorChange: (Boolean) -> Unit = {},
    onShowShareConfirmationChange: (Boolean) -> Unit = {},
    rulesCount: Int = 0,
    onNavigateToRules: () -> Unit = {},
    onNavigateToExcludedApps: () -> Unit = {},
    onOtpExpiryChange: (OtpExpiry) -> Unit = {},
    onHideClipsInExcludedAppsChange: (Boolean) -> Unit = {},
    securitySettings: SecuritySettings = SecuritySettings(),
    lockState: LockState = LockState.Locked,
    isBiometricAvailable: Boolean = false,
    isBiometricEnabled: Boolean = false,
    onAutoLockTimeoutChange: (AutoLockTimeout) -> Unit = {},
    onLockOnScreenOffChange: (Boolean) -> Unit = {},
    onBlockScreenshotsGloballyChange: (Boolean) -> Unit = {},
    onLockNowClick: () -> Unit = {},
    onClearDelayChange: (ClearDelay) -> Unit = {},
    onClearOnLockChange: (Boolean) -> Unit = {},
    onApplyToSensitiveClipsChange: (Boolean) -> Unit = {},
    onHideCodesUntilTappedChange: (Boolean) -> Unit = {},
    onGroupCodeDigitsChange: (Boolean) -> Unit = {},
    onShowTimeWarningChange: (Boolean) -> Unit = {},
    onToggleBiometricUnlock: (activity: FragmentActivity, enable: Boolean) -> Unit = { _, _ -> },
    onChangePassphrase: (
        current: CharArray,
        new: CharArray,
        callback: (CryptoResult<Unit>) -> Unit,
    ) -> Unit = { _, _, _ -> },
    healthSettings: HealthSettings = HealthSettings(),
    onOldPasswordThresholdChange: (OldPasswordThreshold) -> Unit = {},
    onSuggestTotpChange: (Boolean) -> Unit = {},
    onClearIgnoredIssues: () -> Unit = {},
    onNavigateToBackupExport: () -> Unit = {},
    onNavigateToBackupRestore: () -> Unit = {},
    onNavigateToVaultImport: () -> Unit = {},
    lastBackupMetadata: BackupMetadata? = null,
    shouldShowBackupBanner: Boolean = false,
    toolsSettings: ToolsSettings = ToolsSettings(),
    onShowActionButtonChange: (Boolean) -> Unit = {},
    onStripTrackingOnOpenChange: (Boolean) -> Unit = {},
    onWarnLookalikeLinksChange: (Boolean) -> Unit = {},
    onNavigateToTextTools: () -> Unit = {},
    autofillSettings: com.clipvault.app.data.local.AutofillSettings = com.clipvault.app.data.local.AutofillSettings(),
    isAutofillActive: Boolean = false,
    onAutofillMatchingModeChange: (com.clipvault.app.data.local.MatchingMode) -> Unit = {},
    onAutofillAllowNonHttpsChange: (Boolean) -> Unit = {},
    onAutofillOfferSaveChange: (Boolean) -> Unit = {},
    onAutofillShowUnlockChange: (Boolean) -> Unit = {},
    onNavigateToAutofillBlocklist: () -> Unit = {},
    onRefreshAutofillStatus: () -> Unit = {},
    scanSettings: com.clipvault.app.data.local.ScanSettings = com.clipvault.app.data.local.ScanSettings(),
    onWidgetClipCountChange: (Int) -> Unit = {},
    onWidgetIncludeFavoritesChange: (Boolean) -> Unit = {},
    onWidgetShowTextChange: (Boolean) -> Unit = {},
) {
    val spacing = ClipVaultTheme.spacing
    val context = LocalContext.current
    var showThemeSheet by remember { mutableStateOf(false) }
    var showTrashDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var showWidgetCountDialog by remember { mutableStateOf(false) }
    var showWidgetHelpDialog by remember { mutableStateOf(false) }
    var showKeyboardModeDialog by remember { mutableStateOf(false) }
    var showKeyHeightDialog by remember { mutableStateOf(false) }
    var showPauseCaptureDialog by remember { mutableStateOf(false) }
    var showSensitiveHandlingDialog by remember { mutableStateOf(false) }
    var showOtpExpiryDialog by remember { mutableStateOf(false) }
    var showAutoLockDialog by remember { mutableStateOf(false) }
    var showOldPasswordDialog by remember { mutableStateOf(false) }
    var showClearIgnoredDialog by remember { mutableStateOf(false) }
    var showClearDelayDialog by remember { mutableStateOf(false) }
    var showChangePassphraseDialog by remember { mutableStateOf(false) }
    var showMatchingModeDialog by remember { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var tryText by rememberSaveable { mutableStateOf("") }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackbarHostState = remember { SnackbarHostState() }

    // Lifecycle-aware refresh of keyboard status when returning from settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshKeyboardStatus()
                onRefreshAutofillStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Listen for manual cleanup execution results
    LaunchedEffect(cleanupResultFlow) {
        cleanupResultFlow?.collect { result ->
            val message = context.getString(
                R.string.msg_cleanup_result,
                result.expiredDeleted,
                result.trashDeleted,
                result.historyTrashed,
            )
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ClipVaultTopBar(
                title = stringResource(R.string.nav_settings),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            // --- Essentials: Keyboard Status ---
            val (essentialStatusLabel, essentialStatusActionText) = when (keyboardStatus) {
                KeyboardStatus.NOT_ENABLED -> Pair(
                    stringResource(R.string.keyboard_status_not_enabled),
                    stringResource(R.string.action_enable_keyboard),
                )
                KeyboardStatus.ENABLED_NOT_SELECTED -> Pair(
                    stringResource(R.string.keyboard_status_enabled_not_selected),
                    stringResource(R.string.action_switch_keyboard),
                )
                KeyboardStatus.ACTIVE -> Pair(
                    stringResource(R.string.keyboard_status_active),
                    null,
                )
            }
            SectionHeader(title = stringResource(R.string.settings_section_keyboard))
            SettingsItem(
                icon = Icons.Default.Keyboard,
                title = stringResource(R.string.keyboard_status_title),
                subtitle = essentialStatusLabel,
                trailing = if (essentialStatusActionText != null) {
                    {
                        TextButton(
                            onClick = {
                                if (keyboardStatus == KeyboardStatus.NOT_ENABLED) {
                                    onEnableKeyboardClick()
                                } else {
                                    onSwitchKeyboardClick()
                                }
                            },
                        ) {
                            Text(essentialStatusActionText)
                        }
                    }
                } else {
                    null
                },
                onClick = {
                    if (keyboardStatus == KeyboardStatus.NOT_ENABLED) {
                        onEnableKeyboardClick()
                    } else if (keyboardStatus == KeyboardStatus.ENABLED_NOT_SELECTED) {
                        onSwitchKeyboardClick()
                    }
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Essentials: Appearance ---
            SectionHeader(title = stringResource(R.string.settings_section_appearance))
            SettingsItem(
                icon = Icons.Default.Palette,
                title = stringResource(R.string.settings_theme_title),
                subtitle = stringResource(R.string.settings_theme_subtitle),
                onClick = { showThemeSheet = true },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingsItem(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.pref_language),
                    subtitle = stringResource(R.string.pref_language_subtitle),
                    onClick = {
                        val intent = Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Essentials: Vault Security ---
            SectionHeader(title = stringResource(R.string.settings_section_vault_security))
            val essentialAutoLockSubtitle = when (securitySettings.autoLockTimeout) {
                AutoLockTimeout.IMMEDIATE -> stringResource(R.string.settings_vault_autolock_immediate)
                AutoLockTimeout.SEC_30 -> stringResource(R.string.settings_vault_autolock_30s)
                AutoLockTimeout.MIN_1 -> stringResource(R.string.settings_vault_autolock_1m)
                AutoLockTimeout.MIN_5 -> stringResource(R.string.settings_vault_autolock_5m)
                AutoLockTimeout.MIN_15 -> stringResource(R.string.settings_vault_autolock_15m)
            }
            SettingsItem(
                icon = Icons.Default.Timer,
                title = stringResource(R.string.settings_vault_autolock_title),
                subtitle = essentialAutoLockSubtitle,
                onClick = { showAutoLockDialog = true },
            )
            val isVaultSetUpEssential = lockState !is LockState.SetupRequired
            val bioSubtitleEssential = if (!isBiometricAvailable) {
                stringResource(R.string.settings_vault_biometric_unavailable)
            } else {
                stringResource(R.string.settings_vault_biometric_desc)
            }
            SettingsItem(
                icon = Icons.Default.Fingerprint,
                title = stringResource(R.string.settings_vault_biometric_title),
                subtitle = bioSubtitleEssential,
                enabled = isBiometricAvailable && isVaultSetUpEssential,
                trailing = {
                    Switch(
                        checked = isBiometricEnabled,
                        onCheckedChange = { enabled ->
                            val activity = context.findActivity() as? FragmentActivity
                            if (activity != null) {
                                onToggleBiometricUnlock(activity, enabled)
                            }
                        },
                        enabled = isBiometricAvailable && isVaultSetUpEssential,
                    )
                },
                onClick = {
                    if (isBiometricAvailable && isVaultSetUpEssential) {
                        val activity = context.findActivity() as? FragmentActivity
                        if (activity != null) {
                            onToggleBiometricUnlock(activity, !isBiometricEnabled)
                        }
                    }
                },
            )
            SettingsItem(
                icon = Icons.Default.Password,
                title = stringResource(R.string.settings_vault_change_passphrase_title),
                subtitle = stringResource(R.string.settings_vault_change_passphrase_desc),
                enabled = isVaultSetUpEssential,
                onClick = { showChangePassphraseDialog = true },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- More (Stats, Scan, Folders, Backup, Tools) ---
            SectionHeader(title = stringResource(R.string.settings_section_more))
            SettingsItem(
                icon = Icons.Default.BarChart,
                title = stringResource(R.string.title_stats),
                subtitle = stringResource(R.string.desc_stats),
                onClick = onNavigateToStats,
            )
            SettingsItem(
                icon = Icons.Default.DocumentScanner,
                title = stringResource(R.string.title_scan),
                subtitle = stringResource(R.string.settings_tools_scan_desc),
                onClick = onNavigateToScan,
            )
            SettingsItem(
                icon = Icons.Default.Folder,
                title = stringResource(R.string.title_folders),
                subtitle = stringResource(R.string.desc_folders),
                onClick = onNavigateToFolders,
            )
            val essentialLastBackupLabel = if (lastBackupMetadata != null) {
                val formatter = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.getDefault())
                    .withZone(ZoneId.systemDefault())
                stringResource(
                    R.string.settings_backup_last_date,
                    formatter.format(Instant.ofEpochMilli(lastBackupMetadata.timestamp)),
                )
            } else {
                stringResource(R.string.settings_backup_last_never)
            }
            SettingsItem(
                icon = Icons.Default.Backup,
                title = stringResource(R.string.settings_backup_create_title),
                subtitle = essentialLastBackupLabel,
                onClick = onNavigateToBackupExport,
            )
            SettingsItem(
                icon = Icons.Default.Restore,
                title = stringResource(R.string.settings_backup_restore_title),
                subtitle = stringResource(R.string.settings_backup_restore_desc),
                onClick = onNavigateToBackupRestore,
            )
            SettingsItem(
                icon = Icons.Default.Build,
                title = stringResource(R.string.title_text_tools),
                subtitle = stringResource(R.string.desc_text_tools),
                onClick = onNavigateToTextTools,
            )
            SettingsItem(
                icon = Icons.Default.Key,
                title = stringResource(R.string.title_generator),
                subtitle = stringResource(R.string.desc_generator),
                onClick = onNavigateToGenerator,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- About & Setup Guide ---
            SettingsItem(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                title = stringResource(R.string.settings_replay_onboarding_title),
                subtitle = stringResource(R.string.settings_replay_onboarding_desc),
                onClick = onNavigateToOnboarding,
            )
            SettingsItem(
                icon = Icons.Default.Info,
                title = stringResource(R.string.title_about),
                subtitle = stringResource(R.string.about_app_description),
                onClick = onNavigateToAbout,
            )
            SettingsItem(
                icon = Icons.Default.Favorite,
                title = stringResource(R.string.title_support),
                subtitle = stringResource(R.string.desc_support),
                onClick = onNavigateToSupport,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Collapsed Advanced Toggle ---
            SettingsItem(
                icon = Icons.Default.Tune,
                title = stringResource(R.string.settings_section_advanced),
                subtitle = stringResource(R.string.settings_advanced_desc),
                trailing = {
                    Icon(
                        imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                    )
                },
                onClick = { showAdvanced = !showAdvanced },
            )

            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            // --- Verify It Yourself Top Card ---
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.xs)
                    .clickable(onClick = onNavigateToVerify),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.title_verify),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.verify_top_card_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Appearance ---
            SectionHeader(title = stringResource(R.string.settings_section_appearance))
            SettingsItem(
                icon = Icons.Default.Palette,
                title = stringResource(R.string.settings_theme_title),
                subtitle = stringResource(R.string.settings_theme_subtitle),
                onClick = { showThemeSheet = true },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingsItem(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.pref_language),
                    subtitle = stringResource(R.string.pref_language_subtitle),
                    onClick = {
                        val intent = Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))



            // --- Storage & Cleanup ---
            SectionHeader(title = stringResource(R.string.settings_section_storage))
            val trashSubtitle = when (retentionSettings.trashRetention) {
                TrashRetention.DAYS_7 -> stringResource(R.string.retention_days_7)
                TrashRetention.DAYS_30 -> stringResource(R.string.retention_days_30)
                TrashRetention.DAYS_90 -> stringResource(R.string.retention_days_90)
                TrashRetention.NEVER -> stringResource(R.string.retention_never)
            }
            SettingsItem(
                icon = Icons.Default.DeleteSweep,
                title = stringResource(R.string.settings_trash_retention_title),
                subtitle = trashSubtitle,
                onClick = { showTrashDialog = true },
            )

            val historySubtitle = when (retentionSettings.historyRetention) {
                HistoryRetention.FOREVER -> stringResource(R.string.history_retention_forever)
                HistoryRetention.DAYS_30 -> stringResource(R.string.history_retention_days_30)
                HistoryRetention.DAYS_90 -> stringResource(R.string.history_retention_days_90)
                HistoryRetention.DAYS_180 -> stringResource(R.string.history_retention_days_180)
                HistoryRetention.DAYS_365 -> stringResource(R.string.history_retention_days_365)
            }
            SettingsItem(
                icon = Icons.Default.Timer,
                title = stringResource(R.string.settings_history_retention_title),
                subtitle = historySubtitle,
                onClick = { showHistoryDialog = true },
            )

            SettingsItem(
                icon = Icons.Default.HourglassEmpty,
                title = stringResource(R.string.settings_auto_delete_expired_title),
                subtitle = stringResource(R.string.settings_auto_delete_expired_desc),
                trailing = {
                    Switch(
                        checked = retentionSettings.autoDeleteExpired,
                        onCheckedChange = onAutoDeleteExpiredChange,
                    )
                },
                onClick = { onAutoDeleteExpiredChange(!retentionSettings.autoDeleteExpired) },
            )

            SettingsItem(
                icon = Icons.Default.DeleteForever,
                title = stringResource(R.string.settings_empty_trash_title),
                subtitle = if (storageInfo.trashClips > 0) {
                    pluralStringResource(
                        R.plurals.clips_count,
                        storageInfo.trashClips,
                        storageInfo.trashClips,
                    )
                } else {
                    stringResource(R.string.settings_empty_trash_desc)
                },
                onClick = {
                    if (storageInfo.trashClips > 0) {
                        showEmptyTrashConfirm = true
                    }
                },
            )

            SettingsItem(
                icon = Icons.Default.CleaningServices,
                title = stringResource(R.string.settings_run_cleanup_title),
                subtitle = stringResource(R.string.settings_run_cleanup_desc),
                onClick = onRunCleanupNow,
            )

            SettingsItem(
                icon = Icons.Default.Storage,
                title = stringResource(R.string.settings_storage_used_title),
                subtitle = stringResource(
                    R.string.settings_storage_used_desc,
                    storageInfo.formattedSize,
                    pluralStringResource(
                        R.plurals.clips_count,
                        storageInfo.totalClips,
                        storageInfo.totalClips,
                    ),
                ),
                onClick = {},
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))



            // --- Keyboard Section ---
            SectionHeader(title = stringResource(R.string.settings_section_keyboard))

            val (statusLabel, statusActionText) = when (keyboardStatus) {
                KeyboardStatus.NOT_ENABLED -> Pair(
                    stringResource(R.string.keyboard_status_not_enabled),
                    stringResource(R.string.action_enable_keyboard),
                )
                KeyboardStatus.ENABLED_NOT_SELECTED -> Pair(
                    stringResource(R.string.keyboard_status_enabled_not_selected),
                    stringResource(R.string.action_switch_keyboard),
                )
                KeyboardStatus.ACTIVE -> Pair(
                    stringResource(R.string.keyboard_status_active),
                    null,
                )
            }

            SettingsItem(
                icon = Icons.Default.Keyboard,
                title = stringResource(R.string.keyboard_status_title),
                subtitle = statusLabel,
                trailing = if (statusActionText != null) {
                    {
                        TextButton(
                            onClick = {
                                if (keyboardStatus == KeyboardStatus.NOT_ENABLED) {
                                    onEnableKeyboardClick()
                                } else {
                                    onSwitchKeyboardClick()
                                }
                            },
                        ) {
                            Text(statusActionText)
                        }
                    }
                } else {
                    null
                },
                onClick = {
                    if (keyboardStatus == KeyboardStatus.NOT_ENABLED) {
                        onEnableKeyboardClick()
                    } else if (keyboardStatus == KeyboardStatus.ENABLED_NOT_SELECTED) {
                        onSwitchKeyboardClick()
                    }
                },
            )

            val currentModeLabel = when (keyboardSettings.mode) {
                KeyboardMode.CLIPS_ONLY -> stringResource(R.string.keyboard_mode_clips_only)
                KeyboardMode.FULL -> stringResource(R.string.keyboard_mode_full)
            }

            SettingsItem(
                icon = Icons.Default.ViewAgenda,
                title = stringResource(R.string.settings_keyboard_mode_title),
                subtitle = currentModeLabel,
                onClick = { showKeyboardModeDialog = true },
            )

            if (keyboardSettings.mode == KeyboardMode.FULL) {
                val currentHeightLabel = when (keyboardSettings.keyHeight) {
                    KeyHeight.SMALL -> stringResource(R.string.key_height_small)
                    KeyHeight.MEDIUM -> stringResource(R.string.key_height_medium)
                    KeyHeight.LARGE -> stringResource(R.string.key_height_large)
                }
                SettingsItem(
                    icon = Icons.Default.Height,
                    title = stringResource(R.string.settings_key_height_title),
                    subtitle = currentHeightLabel,
                    onClick = { showKeyHeightDialog = true },
                )

                SettingsItem(
                    icon = Icons.Default.Numbers,
                    title = stringResource(R.string.settings_number_row_title),
                    subtitle = stringResource(R.string.settings_number_row_desc),
                    trailing = {
                        Switch(
                            checked = keyboardSettings.numberRowEnabled,
                            onCheckedChange = onNumberRowChange,
                        )
                    },
                    onClick = { onNumberRowChange(!keyboardSettings.numberRowEnabled) },
                )

                SettingsItem(
                    icon = Icons.Default.ChatBubbleOutline,
                    title = stringResource(R.string.settings_key_previews_title),
                    subtitle = stringResource(R.string.settings_key_previews_desc),
                    trailing = {
                        Switch(
                            checked = keyboardSettings.keyPreviewsEnabled,
                            onCheckedChange = onKeyPreviewsChange,
                        )
                    },
                    onClick = { onKeyPreviewsChange(!keyboardSettings.keyPreviewsEnabled) },
                )

                SettingsItem(
                    icon = Icons.Default.TextFields,
                    title = stringResource(R.string.settings_auto_capitalize_title),
                    subtitle = stringResource(R.string.settings_auto_capitalize_desc),
                    trailing = {
                        Switch(
                            checked = keyboardSettings.autoCapitalizeEnabled,
                            onCheckedChange = onAutoCapitalizeChange,
                        )
                    },
                    onClick = { onAutoCapitalizeChange(!keyboardSettings.autoCapitalizeEnabled) },
                )

                SettingsItem(
                    icon = Icons.Default.SpaceBar,
                    title = stringResource(R.string.settings_double_space_period_title),
                    subtitle = stringResource(R.string.settings_double_space_period_desc),
                    trailing = {
                        Switch(
                            checked = keyboardSettings.doubleSpacePeriodEnabled,
                            onCheckedChange = onDoubleSpacePeriodChange,
                        )
                    },
                    onClick = { onDoubleSpacePeriodChange(!keyboardSettings.doubleSpacePeriodEnabled) },
                )
            }

            SettingsItem(
                icon = Icons.Default.Vibration,
                title = stringResource(R.string.settings_keyboard_haptics_title),
                subtitle = stringResource(R.string.settings_keyboard_haptics_desc),
                trailing = {
                    Switch(
                        checked = keyboardSettings.hapticsEnabled,
                        onCheckedChange = onKeyboardHapticsChange,
                    )
                },
                onClick = { onKeyboardHapticsChange(!keyboardSettings.hapticsEnabled) },
            )

            // Try Keyboard Test Field
            OutlinedTextField(
                value = tryText,
                onValueChange = { tryText = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                label = { Text(stringResource(R.string.settings_try_keyboard_title)) },
                placeholder = { Text(stringResource(R.string.settings_try_keyboard_hint)) },
                singleLine = false,
                maxLines = 3,
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.keyboard_privacy_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))



            // --- Auto-save Section ---
            SectionHeader(title = stringResource(R.string.settings_section_auto_save))
            SettingsItem(
                icon = Icons.Default.ContentPaste,
                title = stringResource(R.string.settings_auto_save_title),
                subtitle = stringResource(R.string.settings_auto_save_desc),
                trailing = {
                    Switch(
                        checked = captureSettings.autoCaptureEnabled,
                        onCheckedChange = onAutoCaptureEnabledChange,
                    )
                },
                onClick = { onAutoCaptureEnabledChange(!captureSettings.autoCaptureEnabled) },
            )

            val now = remember { System.currentTimeMillis() }
            val isPaused = captureSettings.isPaused(now)
            val captureStatusSubtitle = when {
                keyboardStatus != KeyboardStatus.ACTIVE ->
                    stringResource(R.string.settings_auto_save_status_keyboard_not_active)
                !captureSettings.autoCaptureEnabled ->
                    stringResource(R.string.settings_auto_save_status_off)
                isPaused -> {
                    val until = captureSettings.pauseCaptureUntil
                    if (until == null || until == Long.MAX_VALUE) {
                        stringResource(R.string.settings_auto_save_status_paused_indefinitely)
                    } else {
                        val minutesLeft = ((until - now) / 60_000L).coerceAtLeast(1)
                        stringResource(R.string.settings_auto_save_status_paused_until, "$minutesLeft min")
                    }
                }
                else -> stringResource(R.string.settings_auto_save_status_active)
            }

            SettingsItem(
                icon = if (isPaused) Icons.Default.Pause else Icons.Default.PlayArrow,
                title = stringResource(R.string.settings_auto_save_status_title),
                subtitle = captureStatusSubtitle,
                trailing = if (isPaused) {
                    {
                        TextButton(onClick = onResumeCapture) {
                            Text(stringResource(R.string.action_resume_capture))
                        }
                    }
                } else if (captureSettings.autoCaptureEnabled && keyboardStatus == KeyboardStatus.ACTIVE) {
                    {
                        TextButton(onClick = { showPauseCaptureDialog = true }) {
                            Text(stringResource(R.string.action_pause_capture))
                        }
                    }
                } else {
                    null
                },
                onClick = {
                    if (isPaused) {
                        onResumeCapture()
                    } else if (captureSettings.autoCaptureEnabled && keyboardStatus == KeyboardStatus.ACTIVE) {
                        showPauseCaptureDialog = true
                    }
                },
            )

            if (captureSettings.autoCaptureEnabled) {
                SettingsItem(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.settings_save_system_sensitive_title),
                    subtitle = stringResource(R.string.settings_save_system_sensitive_desc),
                    trailing = {
                        Switch(
                            checked = captureSettings.saveSystemSensitive,
                            onCheckedChange = onSaveSystemSensitiveChange,
                        )
                    },
                    onClick = { onSaveSystemSensitiveChange(!captureSettings.saveSystemSensitive) },
                )

                SettingsItem(
                    icon = Icons.Default.VisibilityOff,
                    title = stringResource(R.string.settings_skip_incognito_title),
                    subtitle = stringResource(R.string.settings_skip_incognito_desc),
                    trailing = {
                        Switch(
                            checked = captureSettings.skipIncognitoFields,
                            onCheckedChange = onSkipIncognitoFieldsChange,
                        )
                    },
                    onClick = { onSkipIncognitoFieldsChange(!captureSettings.skipIncognitoFields) },
                )

                val sensitiveHandlingSubtitle = when (captureSettings.sensitiveHandling) {
                    SensitiveHandling.SAVE_MASKED -> stringResource(R.string.settings_sensitive_handling_mask)
                    SensitiveHandling.DONT_SAVE -> stringResource(R.string.settings_sensitive_handling_dont_save)
                }
                SettingsItem(
                    icon = Icons.Default.Shield,
                    title = stringResource(R.string.settings_sensitive_handling_title),
                    subtitle = sensitiveHandlingSubtitle,
                    onClick = { showSensitiveHandlingDialog = true },
                )

                SettingsItem(
                    icon = Icons.Default.Notifications,
                    title = stringResource(R.string.settings_show_saved_indicator_title),
                    subtitle = stringResource(R.string.settings_show_saved_indicator_desc),
                    trailing = {
                        Switch(
                            checked = captureSettings.showSavedIndicator,
                            onCheckedChange = onShowSavedIndicatorChange,
                        )
                    },
                    onClick = { onShowSavedIndicatorChange(!captureSettings.showSavedIndicator) },
                )
            }

            val rulesCountText = pluralStringResource(R.plurals.settings_rules_count, rulesCount, rulesCount)
            val excludedAppsCount = captureSettings.excludedPackages.size
            val excludedCountText = pluralStringResource(
                R.plurals.settings_excluded_apps_count,
                excludedAppsCount,
                excludedAppsCount,
            )
            Text(
                text = stringResource(R.string.settings_rules_excluded_summary, rulesCountText, excludedCountText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
            )

            SettingsItem(
                icon = Icons.AutoMirrored.Filled.Rule,
                title = stringResource(R.string.settings_clip_rules_title),
                subtitle = stringResource(R.string.settings_clip_rules_desc),
                onClick = onNavigateToRules,
            )

            SettingsItem(
                icon = Icons.Default.Block,
                title = stringResource(R.string.settings_excluded_apps_title),
                subtitle = stringResource(R.string.settings_excluded_apps_desc),
                onClick = onNavigateToExcludedApps,
            )

            SettingsItem(
                icon = Icons.Default.Schedule,
                title = stringResource(R.string.settings_otp_expiry_title),
                subtitle = formatOtpExpiryLabel(captureSettings.otpExpiry),
                onClick = { showOtpExpiryDialog = true },
            )

            SettingsItem(
                icon = Icons.Default.VisibilityOff,
                title = stringResource(R.string.settings_hide_clips_excluded_title),
                subtitle = stringResource(R.string.settings_hide_clips_excluded_desc),
                trailing = {
                    Switch(
                        checked = captureSettings.hideClipsInExcludedApps,
                        onCheckedChange = onHideClipsInExcludedAppsChange,
                    )
                },
                onClick = { onHideClipsInExcludedAppsChange(!captureSettings.hideClipsInExcludedApps) },
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_auto_save_privacy_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Save from other apps Section ---
            SectionHeader(title = stringResource(R.string.settings_section_share_target))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(8.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_save_from_apps_info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.settings_process_text_oem_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = spacing.xs),
                    )
                }
            }

            SettingsItem(
                icon = Icons.Default.Share,
                title = stringResource(R.string.settings_show_share_confirmation_title),
                subtitle = stringResource(R.string.settings_show_share_confirmation_desc),
                trailing = {
                    Switch(
                        checked = captureSettings.showShareConfirmation,
                        onCheckedChange = onShowShareConfirmationChange,
                    )
                },
                onClick = { onShowShareConfirmationChange(!captureSettings.showShareConfirmation) },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Vault Security ---
            SectionHeader(title = stringResource(R.string.settings_section_vault_security))

            val autoLockSubtitle = when (securitySettings.autoLockTimeout) {
                AutoLockTimeout.IMMEDIATE -> stringResource(R.string.settings_vault_autolock_immediate)
                AutoLockTimeout.SEC_30 -> stringResource(R.string.settings_vault_autolock_30s)
                AutoLockTimeout.MIN_1 -> stringResource(R.string.settings_vault_autolock_1m)
                AutoLockTimeout.MIN_5 -> stringResource(R.string.settings_vault_autolock_5m)
                AutoLockTimeout.MIN_15 -> stringResource(R.string.settings_vault_autolock_15m)
            }
            SettingsItem(
                icon = Icons.Default.Timer,
                title = stringResource(R.string.settings_vault_autolock_title),
                subtitle = autoLockSubtitle,
                onClick = { showAutoLockDialog = true },
            )

            SettingsItem(
                icon = Icons.Default.PowerSettingsNew,
                title = stringResource(R.string.settings_vault_screen_off_title),
                subtitle = stringResource(R.string.settings_vault_screen_off_desc),
                trailing = {
                    Switch(
                        checked = securitySettings.lockOnScreenOff,
                        onCheckedChange = onLockOnScreenOffChange,
                    )
                },
                onClick = { onLockOnScreenOffChange(!securitySettings.lockOnScreenOff) },
            )

            val isVaultSetUp = lockState !is LockState.SetupRequired
            val bioSubtitle = if (!isBiometricAvailable) {
                stringResource(R.string.settings_vault_biometric_unavailable)
            } else {
                stringResource(R.string.settings_vault_biometric_desc)
            }
            SettingsItem(
                icon = Icons.Default.Fingerprint,
                title = stringResource(R.string.settings_vault_biometric_title),
                subtitle = bioSubtitle,
                enabled = isBiometricAvailable && isVaultSetUp,
                trailing = {
                    Switch(
                        checked = isBiometricEnabled,
                        onCheckedChange = { enabled ->
                            val activity = context.findActivity() as? FragmentActivity
                            if (activity != null) {
                                onToggleBiometricUnlock(activity, enabled)
                            }
                        },
                        enabled = isBiometricAvailable && isVaultSetUp,
                    )
                },
                onClick = {
                    if (isBiometricAvailable && isVaultSetUp) {
                        val activity = context.findActivity() as? FragmentActivity
                        if (activity != null) {
                            onToggleBiometricUnlock(activity, !isBiometricEnabled)
                        }
                    }
                },
            )

            SettingsItem(
                icon = Icons.Default.Password,
                title = stringResource(R.string.settings_vault_change_passphrase_title),
                subtitle = stringResource(R.string.settings_vault_change_passphrase_desc),
                enabled = isVaultSetUp,
                onClick = { showChangePassphraseDialog = true },
            )

            SettingsItem(
                icon = Icons.Default.Screenshot,
                title = stringResource(R.string.settings_vault_block_screenshots_title),
                subtitle = stringResource(R.string.settings_vault_block_screenshots_desc),
                trailing = {
                    Switch(
                        checked = securitySettings.blockScreenshotsGlobally,
                        onCheckedChange = onBlockScreenshotsGloballyChange,
                    )
                },
                onClick = { onBlockScreenshotsGloballyChange(!securitySettings.blockScreenshotsGlobally) },
            )

            val isUnlocked = lockState is LockState.Unlocked
            SettingsItem(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.settings_vault_lock_now_title),
                subtitle = stringResource(R.string.settings_vault_lock_now_desc),
                enabled = isUnlocked,
                onClick = onLockNowClick,
            )

            SettingsItem(
                icon = Icons.Default.VisibilityOff,
                title = stringResource(R.string.settings_totp_hide_codes_title),
                subtitle = stringResource(R.string.settings_totp_hide_codes_desc),
                trailing = {
                    Switch(
                        checked = securitySettings.hideCodesUntilTapped,
                        onCheckedChange = onHideCodesUntilTappedChange,
                    )
                },
                onClick = { onHideCodesUntilTappedChange(!securitySettings.hideCodesUntilTapped) },
            )

            SettingsItem(
                icon = Icons.Default.SpaceBar,
                title = stringResource(R.string.settings_totp_group_digits_title),
                subtitle = stringResource(R.string.settings_totp_group_digits_desc),
                trailing = {
                    Switch(
                        checked = securitySettings.groupCodeDigits,
                        onCheckedChange = onGroupCodeDigitsChange,
                    )
                },
                onClick = { onGroupCodeDigitsChange(!securitySettings.groupCodeDigits) },
            )

            SettingsItem(
                icon = Icons.Default.Schedule,
                title = stringResource(R.string.settings_totp_time_warning_title),
                subtitle = stringResource(R.string.settings_totp_time_warning_desc),
                trailing = {
                    Switch(
                        checked = securitySettings.showTimeWarning,
                        onCheckedChange = onShowTimeWarningChange,
                    )
                },
                onClick = { onShowTimeWarningChange(!securitySettings.showTimeWarning) },
            )

            SettingsItem(
                icon = Icons.Default.Download,
                title = stringResource(R.string.settings_vault_import_title),
                subtitle = stringResource(R.string.settings_vault_import_desc),
                onClick = onNavigateToVaultImport,
            )

            val oldPasswordSubtitle = when (healthSettings.oldPasswordThreshold) {
                OldPasswordThreshold.DAY_90 -> stringResource(R.string.settings_health_old_90)
                OldPasswordThreshold.DAY_180 -> stringResource(R.string.settings_health_old_180)
                OldPasswordThreshold.YEAR_1 -> stringResource(R.string.settings_health_old_1y)
                OldPasswordThreshold.YEAR_2 -> stringResource(R.string.settings_health_old_2y)
                OldPasswordThreshold.NEVER -> stringResource(R.string.settings_health_old_never)
            }
            SettingsItem(
                icon = Icons.Default.Schedule,
                title = stringResource(R.string.settings_health_old_password_title),
                subtitle = oldPasswordSubtitle,
                onClick = { showOldPasswordDialog = true },
            )

            SettingsItem(
                icon = Icons.Default.Shield,
                title = stringResource(R.string.settings_health_suggest_totp_title),
                subtitle = stringResource(R.string.settings_health_suggest_totp_desc),
                trailing = {
                    Switch(
                        checked = healthSettings.suggestTotp,
                        onCheckedChange = onSuggestTotpChange,
                    )
                },
                onClick = { onSuggestTotpChange(!healthSettings.suggestTotp) },
            )

            SettingsItem(
                icon = Icons.Default.Restore,
                title = stringResource(R.string.settings_health_clear_ignored_title),
                subtitle = stringResource(R.string.settings_health_clear_ignored_desc),
                onClick = { showClearIgnoredDialog = true },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Clipboard Actions & Link Safety ---
            SectionHeader(title = stringResource(R.string.settings_section_clipboard))

            SettingsItem(
                icon = Icons.Default.OpenInBrowser,
                title = stringResource(R.string.settings_show_action_button_title),
                subtitle = stringResource(R.string.settings_show_action_button_desc),
                trailing = {
                    Switch(
                        checked = toolsSettings.showActionButton,
                        onCheckedChange = onShowActionButtonChange,
                    )
                },
                onClick = { onShowActionButtonChange(!toolsSettings.showActionButton) },
            )

            SettingsItem(
                icon = Icons.Default.FilterAlt,
                title = stringResource(R.string.settings_strip_tracking_title),
                subtitle = stringResource(R.string.settings_strip_tracking_desc),
                trailing = {
                    Switch(
                        checked = toolsSettings.stripTrackingOnOpen,
                        onCheckedChange = onStripTrackingOnOpenChange,
                    )
                },
                onClick = { onStripTrackingOnOpenChange(!toolsSettings.stripTrackingOnOpen) },
            )

            SettingsItem(
                icon = Icons.Default.Warning,
                title = stringResource(R.string.settings_warn_lookalike_title),
                subtitle = stringResource(R.string.settings_warn_lookalike_desc),
                trailing = {
                    Switch(
                        checked = toolsSettings.warnLookalikeLinks,
                        onCheckedChange = onWarnLookalikeLinksChange,
                    )
                },
                onClick = { onWarnLookalikeLinksChange(!toolsSettings.warnLookalikeLinks) },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Clipboard Safety ---
            SectionHeader(title = stringResource(R.string.settings_section_clipboard_safety))

            val clearDelaySubtitle = when (securitySettings.clearDelay) {
                ClearDelay.OFF -> stringResource(R.string.settings_autoclear_off)
                ClearDelay.SEC_15 -> stringResource(R.string.settings_autoclear_15s)
                ClearDelay.SEC_30 -> stringResource(R.string.settings_autoclear_30s)
                ClearDelay.SEC_60 -> stringResource(R.string.settings_autoclear_60s)
                ClearDelay.MIN_2 -> stringResource(R.string.settings_autoclear_2m)
            }
            SettingsItem(
                icon = Icons.Default.Timer,
                title = stringResource(R.string.settings_autoclear_title),
                subtitle = clearDelaySubtitle,
                onClick = { showClearDelayDialog = true },
            )

            SettingsItem(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.settings_autoclear_on_lock_title),
                subtitle = stringResource(R.string.settings_autoclear_on_lock_desc),
                trailing = {
                    Switch(
                        checked = securitySettings.clearOnLock,
                        onCheckedChange = onClearOnLockChange,
                    )
                },
                onClick = { onClearOnLockChange(!securitySettings.clearOnLock) },
            )

            SettingsItem(
                icon = Icons.Default.Shield,
                title = stringResource(R.string.settings_autoclear_sensitive_clips_title),
                subtitle = stringResource(R.string.settings_autoclear_sensitive_clips_desc),
                trailing = {
                    Switch(
                        checked = securitySettings.applyToSensitiveClips,
                        onCheckedChange = onApplyToSensitiveClipsChange,
                    )
                },
                onClick = { onApplyToSensitiveClipsChange(!securitySettings.applyToSensitiveClips) },
            )

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_autoclear_explanation),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Tools ---
            SectionHeader(title = stringResource(R.string.settings_section_tools))
            SettingsItem(
                icon = Icons.Default.Build,
                title = stringResource(R.string.title_text_tools),
                subtitle = stringResource(R.string.desc_text_tools),
                onClick = onNavigateToTextTools,
            )
            SettingsItem(
                icon = Icons.Default.Key,
                title = stringResource(R.string.title_generator),
                subtitle = stringResource(R.string.desc_generator),
                onClick = onNavigateToGenerator,
            )
            SettingsItem(
                icon = Icons.Default.Folder,
                title = stringResource(R.string.title_folders),
                subtitle = stringResource(R.string.desc_folders),
                onClick = onNavigateToFolders,
            )
            SettingsItem(
                icon = Icons.Default.BarChart,
                title = stringResource(R.string.title_stats),
                subtitle = stringResource(R.string.desc_stats),
                onClick = onNavigateToStats,
            )
            SettingsItem(
                icon = Icons.Default.DocumentScanner,
                title = stringResource(R.string.title_scan),
                subtitle = stringResource(R.string.settings_tools_scan_desc),
                onClick = onNavigateToScan,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Quick Access (Widgets & Tiles) ---
            SectionHeader(title = stringResource(R.string.settings_quick_access_title))
            SettingsItem(
                icon = Icons.Filled.PushPin,
                title = stringResource(R.string.settings_widget_count_title),
                subtitle = stringResource(R.string.settings_widget_count_desc, scanSettings.widgetClipCount),
                onClick = { showWidgetCountDialog = true },
            )
            SettingsItem(
                icon = Icons.Default.Favorite,
                title = stringResource(R.string.settings_widget_include_favorites_title),
                subtitle = stringResource(R.string.settings_widget_include_favorites_desc),
                trailing = {
                    Switch(
                        checked = scanSettings.widgetIncludeFavorites,
                        onCheckedChange = onWidgetIncludeFavoritesChange,
                    )
                },
                onClick = { onWidgetIncludeFavoritesChange(!scanSettings.widgetIncludeFavorites) },
            )
            SettingsItem(
                icon = Icons.Filled.Visibility,
                title = stringResource(R.string.settings_widget_show_text_title),
                subtitle = stringResource(R.string.settings_widget_show_text_desc),
                trailing = {
                    Switch(
                        checked = scanSettings.widgetShowText,
                        onCheckedChange = onWidgetShowTextChange,
                    )
                },
                onClick = { onWidgetShowTextChange(!scanSettings.widgetShowText) },
            )
            SettingsItem(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                title = stringResource(R.string.settings_quick_access_help_title),
                subtitle = stringResource(R.string.settings_quick_access_help_desc),
                onClick = { showWidgetHelpDialog = true },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Autofill ---
            SectionHeader(title = stringResource(R.string.autofill_settings_title))
            SettingsItem(
                icon = Icons.Default.Key,
                title = stringResource(R.string.autofill_settings_title),
                subtitle = if (isAutofillActive) {
                    stringResource(R.string.autofill_status_active)
                } else {
                    stringResource(R.string.autofill_status_not_setup)
                },
                trailing = if (!isAutofillActive) {
                    {
                        TextButton(
                            onClick = {
                                try {
                                    val action = android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE
                                    val intent = Intent(action).apply {
                                        data = android.net.Uri.parse("package:com.clipvault.app")
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    try {
                                        val intent = Intent(android.provider.Settings.ACTION_SETTINGS)
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        // Ignore
                                    }
                                }
                            },
                        ) {
                            Text(stringResource(R.string.autofill_enable_button))
                        }
                    }
                } else null,
                onClick = {},
            )

            Text(
                text = stringResource(R.string.autofill_info_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
            )

            val isBase = autofillSettings.matchingMode ==
                com.clipvault.app.data.local.MatchingMode.BASE_DOMAIN
            val matchingSubtitle = if (isBase) {
                stringResource(R.string.autofill_matching_mode_base)
            } else {
                stringResource(R.string.autofill_matching_mode_exact)
            }
            SettingsItem(
                icon = Icons.Default.OpenInBrowser,
                title = stringResource(R.string.autofill_matching_mode_title),
                subtitle = matchingSubtitle,
                onClick = { showMatchingModeDialog = true },
            )

            SettingsItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.autofill_allow_non_https_title),
                subtitle = stringResource(R.string.autofill_allow_non_https_desc),
                trailing = {
                    Switch(
                        checked = autofillSettings.allowOnNonHttps,
                        onCheckedChange = onAutofillAllowNonHttpsChange,
                    )
                },
                onClick = { onAutofillAllowNonHttpsChange(!autofillSettings.allowOnNonHttps) },
            )

            SettingsItem(
                icon = Icons.Default.ContentPaste,
                title = stringResource(R.string.autofill_offer_save_title),
                subtitle = stringResource(R.string.autofill_offer_save_desc),
                trailing = {
                    Switch(
                        checked = autofillSettings.offerToSaveLogins,
                        onCheckedChange = onAutofillOfferSaveChange,
                    )
                },
                onClick = { onAutofillOfferSaveChange(!autofillSettings.offerToSaveLogins) },
            )

            SettingsItem(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.autofill_show_unlock_title),
                subtitle = stringResource(R.string.autofill_show_unlock_desc),
                trailing = {
                    Switch(
                        checked = autofillSettings.showUnlockPrompt,
                        onCheckedChange = onAutofillShowUnlockChange,
                    )
                },
                onClick = { onAutofillShowUnlockChange(!autofillSettings.showUnlockPrompt) },
            )

            SettingsItem(
                icon = Icons.Default.Block,
                title = stringResource(R.string.autofill_blocklist_title),
                subtitle = stringResource(R.string.autofill_blocklist_subtitle, autofillSettings.blocklist.size),
                onClick = onNavigateToAutofillBlocklist,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Backup & Restore ---
            SectionHeader(title = stringResource(R.string.settings_section_backup))

            if (shouldShowBackupBanner) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md, vertical = spacing.xs),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_backup_banner_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.settings_backup_banner_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }

            val lastBackupLabel = if (lastBackupMetadata != null) {
                val formatter = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.getDefault())
                    .withZone(ZoneId.systemDefault())
                stringResource(
                    R.string.settings_backup_last_date,
                    formatter.format(Instant.ofEpochMilli(lastBackupMetadata.timestamp)),
                )
            } else {
                stringResource(R.string.settings_backup_last_never)
            }

            SettingsItem(
                icon = Icons.Default.Backup,
                title = stringResource(R.string.settings_backup_create_title),
                subtitle = lastBackupLabel,
                onClick = onNavigateToBackupExport,
            )

            SettingsItem(
                icon = Icons.Default.Restore,
                title = stringResource(R.string.settings_backup_restore_title),
                subtitle = stringResource(R.string.settings_backup_restore_desc),
                onClick = onNavigateToBackupRestore,
            )

            BackupInfoCard(
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            // --- Support & About ---
            SectionHeader(title = stringResource(R.string.settings_section_support))
            SettingsItem(
                icon = Icons.Default.Favorite,
                title = stringResource(R.string.title_support),
                subtitle = stringResource(R.string.desc_support),
                onClick = onNavigateToSupport,
            )

            SectionHeader(title = stringResource(R.string.settings_section_about))
            SettingsItem(
                icon = Icons.Default.Info,
                title = stringResource(R.string.title_about),
                subtitle = stringResource(R.string.about_app_description),
                onClick = onNavigateToAbout,
            )
            SettingsItem(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                title = stringResource(R.string.settings_replay_onboarding_title),
                subtitle = stringResource(R.string.settings_replay_onboarding_desc),
                onClick = onNavigateToOnboarding,
            )

            // --- Developer / Debug (Debug builds only) ---
            if (BuildConfig.DEBUG) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))


                SectionHeader(title = stringResource(R.string.settings_section_developer))
                SettingsItem(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.settings_theme_preview_title),
                    subtitle = stringResource(R.string.settings_theme_preview_subtitle),
                    onClick = onNavigateToThemePreview,
                )
            }
                }
            }
        }
    }

    if (showOtpExpiryDialog) {
        OtpExpiryPickerDialog(
            current = captureSettings.otpExpiry,
            onSelect = { expiry ->
                onOtpExpiryChange(expiry)
                showOtpExpiryDialog = false
            },
            onDismiss = { showOtpExpiryDialog = false },
        )
    }

    if (showThemeSheet) {
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.lg),
            ) {
                ThemeSettingsSection(
                    settings = themeSettings,
                    onModeChange = onModeChange,
                    onAccentChange = onAccentChange,
                    onAmoledChange = onAmoledChange,
                    onHighContrastChange = onHighContrastChange,
                )
            }
        }
    }

    if (showTrashDialog) {
        val options = listOf(
            RadioDialogOption(TrashRetention.DAYS_7, stringResource(R.string.retention_days_7)),
            RadioDialogOption(TrashRetention.DAYS_30, stringResource(R.string.retention_days_30)),
            RadioDialogOption(TrashRetention.DAYS_90, stringResource(R.string.retention_days_90)),
            RadioDialogOption(TrashRetention.NEVER, stringResource(R.string.retention_never)),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_trash_retention_title),
            options = options,
            selected = retentionSettings.trashRetention,
            onSelect = onTrashRetentionChange,
            onDismiss = { showTrashDialog = false },
        )
    }

    if (showHistoryDialog) {
        val options = listOf(
            RadioDialogOption(HistoryRetention.FOREVER, stringResource(R.string.history_retention_forever)),
            RadioDialogOption(HistoryRetention.DAYS_30, stringResource(R.string.history_retention_days_30)),
            RadioDialogOption(HistoryRetention.DAYS_90, stringResource(R.string.history_retention_days_90)),
            RadioDialogOption(HistoryRetention.DAYS_180, stringResource(R.string.history_retention_days_180)),
            RadioDialogOption(HistoryRetention.DAYS_365, stringResource(R.string.history_retention_days_365)),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_history_retention_title),
            options = options,
            selected = retentionSettings.historyRetention,
            onSelect = onRequestHistoryRetentionChange,
            onDismiss = { showHistoryDialog = false },
        )
    }

    if (showKeyboardModeDialog) {
        val options = listOf(
            RadioDialogOption(
                value = KeyboardMode.FULL,
                title = stringResource(R.string.keyboard_mode_full),
                enabled = true,
            ),
            RadioDialogOption(
                value = KeyboardMode.CLIPS_ONLY,
                title = stringResource(R.string.keyboard_mode_clips_only),
                enabled = true,
            ),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_keyboard_mode_title),
            options = options,
            selected = keyboardSettings.mode,
            onSelect = onKeyboardModeChange,
            onDismiss = { showKeyboardModeDialog = false },
        )
    }

    if (showKeyHeightDialog) {
        val options = listOf(
            RadioDialogOption(KeyHeight.SMALL, stringResource(R.string.key_height_small)),
            RadioDialogOption(KeyHeight.MEDIUM, stringResource(R.string.key_height_medium)),
            RadioDialogOption(KeyHeight.LARGE, stringResource(R.string.key_height_large)),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_key_height_title),
            options = options,
            selected = keyboardSettings.keyHeight,
            onSelect = onKeyHeightChange,
            onDismiss = { showKeyHeightDialog = false },
        )
    }

    // Pause Capture Duration Dialog
    if (showPauseCaptureDialog) {
        val options = listOf(
            RadioDialogOption(
                value = 15 * 60 * 1000L,
                title = stringResource(R.string.pause_capture_15m),
            ),
            RadioDialogOption(
                value = 60 * 60 * 1000L,
                title = stringResource(R.string.pause_capture_1h),
            ),
            RadioDialogOption(
                value = -1L,
                title = stringResource(R.string.pause_capture_indefinitely),
            ),
        )
        RadioOptionDialog(
            title = stringResource(R.string.dialog_pause_capture_title),
            options = options,
            selected = 15 * 60 * 1000L,
            onSelect = { selected ->
                showPauseCaptureDialog = false
                if (selected == -1L) {
                    onPauseCaptureIndefinitely()
                } else {
                    onPauseCaptureFor(selected)
                }
            },
            onDismiss = { showPauseCaptureDialog = false },
        )
    }

    // Sensitive Content Handling Dialog
    if (showSensitiveHandlingDialog) {
        val options = listOf(
            RadioDialogOption(
                value = SensitiveHandling.SAVE_MASKED,
                title = stringResource(R.string.settings_sensitive_handling_mask),
            ),
            RadioDialogOption(
                value = SensitiveHandling.DONT_SAVE,
                title = stringResource(R.string.settings_sensitive_handling_dont_save),
            ),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_sensitive_handling_title),
            options = options,
            selected = captureSettings.sensitiveHandling,
            onSelect = { handling ->
                showSensitiveHandlingDialog = false
                onSensitiveHandlingChange(handling)
            },
            onDismiss = { showSensitiveHandlingDialog = false },
        )
    }

    // History Retention Change Preview Confirmation Dialog
    historyPreview?.let { preview ->
        val retentionLabel = when (preview.retention) {
            HistoryRetention.FOREVER -> stringResource(R.string.history_retention_forever)
            HistoryRetention.DAYS_30 -> stringResource(R.string.history_retention_days_30)
            HistoryRetention.DAYS_90 -> stringResource(R.string.history_retention_days_90)
            HistoryRetention.DAYS_180 -> stringResource(R.string.history_retention_days_180)
            HistoryRetention.DAYS_365 -> stringResource(R.string.history_retention_days_365)
        }
        ConfirmationDialog(
            title = stringResource(R.string.dialog_history_retention_confirm_title),
            message = stringResource(
                R.string.dialog_history_retention_confirm_message,
                retentionLabel,
                preview.affectedCount,
            ),
            confirmLabel = stringResource(R.string.action_trash),
            onConfirm = {
                onConfirmHistoryRetentionChange(preview.retention)
            },
            onDismiss = onDismissHistoryPreview,
        )
    }

    // Empty Trash Confirmation Dialog
    if (showEmptyTrashConfirm) {
        ConfirmationDialog(
            title = stringResource(R.string.dialog_empty_trash_title),
            message = stringResource(
                R.string.dialog_empty_trash_count_message,
                storageInfo.trashClips,
            ),
            confirmLabel = stringResource(R.string.action_empty_trash),
            onConfirm = {
                onEmptyTrash()
                showEmptyTrashConfirm = false
            },
            onDismiss = { showEmptyTrashConfirm = false },
        )
    }

    if (showAutoLockDialog) {
        val options = listOf(
            RadioDialogOption(AutoLockTimeout.IMMEDIATE, stringResource(R.string.settings_vault_autolock_immediate)),
            RadioDialogOption(AutoLockTimeout.SEC_30, stringResource(R.string.settings_vault_autolock_30s)),
            RadioDialogOption(AutoLockTimeout.MIN_1, stringResource(R.string.settings_vault_autolock_1m)),
            RadioDialogOption(AutoLockTimeout.MIN_5, stringResource(R.string.settings_vault_autolock_5m)),
            RadioDialogOption(AutoLockTimeout.MIN_15, stringResource(R.string.settings_vault_autolock_15m)),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_vault_autolock_title),
            options = options,
            selected = securitySettings.autoLockTimeout,
            onSelect = { timeout ->
                onAutoLockTimeoutChange(timeout)
                showAutoLockDialog = false
            },
            onDismiss = { showAutoLockDialog = false },
        )
    }

    if (showClearDelayDialog) {
        val options = listOf(
            RadioDialogOption(ClearDelay.OFF, stringResource(R.string.settings_autoclear_off)),
            RadioDialogOption(ClearDelay.SEC_15, stringResource(R.string.settings_autoclear_15s)),
            RadioDialogOption(ClearDelay.SEC_30, stringResource(R.string.settings_autoclear_30s)),
            RadioDialogOption(ClearDelay.SEC_60, stringResource(R.string.settings_autoclear_60s)),
            RadioDialogOption(ClearDelay.MIN_2, stringResource(R.string.settings_autoclear_2m)),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_autoclear_dialog_title),
            options = options,
            selected = securitySettings.clearDelay,
            onSelect = { delay ->
                onClearDelayChange(delay)
                showClearDelayDialog = false
            },
            onDismiss = { showClearDelayDialog = false },
        )
    }

    if (showChangePassphraseDialog) {
        ChangePassphraseDialog(
            onDismiss = { showChangePassphraseDialog = false },
            onConfirmChange = onChangePassphrase,
        )
    }

    if (showOldPasswordDialog) {
        val options = listOf(
            RadioDialogOption(OldPasswordThreshold.DAY_90, stringResource(R.string.settings_health_old_90)),
            RadioDialogOption(OldPasswordThreshold.DAY_180, stringResource(R.string.settings_health_old_180)),
            RadioDialogOption(OldPasswordThreshold.YEAR_1, stringResource(R.string.settings_health_old_1y)),
            RadioDialogOption(OldPasswordThreshold.YEAR_2, stringResource(R.string.settings_health_old_2y)),
            RadioDialogOption(OldPasswordThreshold.NEVER, stringResource(R.string.settings_health_old_never)),
        )
        RadioOptionDialog(
            title = stringResource(R.string.settings_health_old_password_title),
            options = options,
            selected = healthSettings.oldPasswordThreshold,
            onSelect = { threshold ->
                onOldPasswordThresholdChange(threshold)
                showOldPasswordDialog = false
            },
            onDismiss = { showOldPasswordDialog = false },
        )
    }

    if (showClearIgnoredDialog) {
        val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { showClearIgnoredDialog = false },
            title = { Text(stringResource(R.string.settings_health_clear_ignored_dialog_title)) },
            text = { Text(stringResource(R.string.settings_health_clear_ignored_dialog_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearIgnoredIssues()
                        showClearIgnoredDialog = false
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.settings_health_ignored_cleared),
                            )
                        }
                    },
                ) {
                    Text(stringResource(R.string.settings_health_clear_ignored_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearIgnoredDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showMatchingModeDialog) {
        val options = listOf(
            RadioDialogOption(
                value = com.clipvault.app.data.local.MatchingMode.BASE_DOMAIN,
                title = stringResource(R.string.autofill_matching_mode_base),
            ),
            RadioDialogOption(
                value = com.clipvault.app.data.local.MatchingMode.EXACT_HOST,
                title = stringResource(R.string.autofill_matching_mode_exact),
            ),
        )
        RadioOptionDialog(
            title = stringResource(R.string.autofill_matching_mode_title),
            options = options,
            selected = autofillSettings.matchingMode,
            onSelect = { mode ->
                onAutofillMatchingModeChange(mode)
                showMatchingModeDialog = false
            },
            onDismiss = { showMatchingModeDialog = false },
        )
    }

    if (showWidgetCountDialog) {
        val countOptions = listOf(3, 5, 8).map { count ->
            RadioDialogOption(
                value = count,
                title = stringResource(R.string.settings_widget_count_desc, count),
            )
        }
        RadioOptionDialog(
            title = stringResource(R.string.settings_widget_count_title),
            options = countOptions,
            selected = scanSettings.widgetClipCount,
            onSelect = { count ->
                onWidgetClipCountChange(count)
                showWidgetCountDialog = false
            },
            onDismiss = { showWidgetCountDialog = false },
        )
    }

    if (showWidgetHelpDialog) {
        AlertDialog(
            onDismissRequest = { showWidgetHelpDialog = false },
            title = { Text(stringResource(R.string.settings_quick_access_help_title)) },
            text = { Text(stringResource(R.string.settings_quick_access_help_desc)) },
            confirmButton = {
                TextButton(onClick = { showWidgetHelpDialog = false }) {
                    Text(stringResource(R.string.scan_qr_done))
                }
            },
        )
    }
}
