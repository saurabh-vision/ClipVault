package com.clipvault.app.features.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.BackupMetadata
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.components.AppSearchField
import com.clipvault.app.ui.components.EmptyState
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
@Suppress("LongParameterList")
fun SettingsHomeScreen(
    keyboardStatus: KeyboardStatus,
    isTileConfirmed: Boolean,
    lastBackupMetadata: BackupMetadata?,
    lockState: LockState,
    captureSettings: CaptureSettings,
    themeSettings: ThemeSettings,
    retentionSettings: RetentionSettings,
    storageInfo: StorageInfo,
    onRefreshStatus: () -> Unit,
    onFixKeyboard: () -> Unit,
    onFixTile: () -> Unit,
    onFixBackup: () -> Unit,
    onFixVault: () -> Unit,
    onFixNotification: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val context = LocalContext.current
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    val healthSummary = remember(
        keyboardStatus,
        isTileConfirmed,
        lastBackupMetadata,
        lockState,
        captureSettings.ongoingNotificationEnabled,
        hasNotificationPermission,
    ) {
        SettingsHealthEvaluator.evaluate(
            keyboardStatus = keyboardStatus,
            isTileConfirmed = isTileConfirmed,
            lastBackupTimestampMs = lastBackupMetadata?.timestamp,
            nowMs = System.currentTimeMillis(),
            lockState = lockState,
            ongoingNotificationEnabled = captureSettings.ongoingNotificationEnabled,
            hasNotificationPermission = hasNotificationPermission,
        )
    }

    val searchResults = remember(searchQuery) {
        SettingsCatalog.search(searchQuery) { resId -> context.getString(resId) }
    }

    ScreenScaffold(
        title = stringResource(R.string.nav_settings),
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            AppSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = stringResource(R.string.settings_search_hint),
                modifier = Modifier.fillMaxWidth(),
            )

            if (searchQuery.isNotBlank()) {
                if (searchResults.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.SearchOff,
                        message = stringResource(R.string.settings_search_empty),
                    )
                } else {
                    searchResults.forEach { entry ->
                        SettingRowItem(
                            icon = categoryIcon(entry.category),
                            title = stringResource(entry.titleRes),
                            helperText = stringResource(entry.descRes),
                            currentValue = stringResource(categoryTitleRes(entry.category)),
                            onClick = { onOpenCategory(entry.category) },
                        )
                    }
                }
            } else {
                val keyboardText = when (keyboardStatus) {
                    KeyboardStatus.ACTIVE -> stringResource(R.string.settings_health_ok)
                    KeyboardStatus.ENABLED_NOT_SELECTED -> stringResource(R.string.keyboard_status_enabled_not_selected)
                    KeyboardStatus.NOT_ENABLED -> stringResource(R.string.settings_health_needs_setup)
                }
                val tileText = stringResource(
                    if (isTileConfirmed) R.string.settings_health_ok else R.string.settings_health_needs_setup,
                )
                val backupText = when (healthSummary.backupTone) {
                    HealthTone.GOOD -> formatBackupDate(lastBackupMetadata?.timestamp)
                    else -> if (lastBackupMetadata == null) {
                        stringResource(R.string.settings_cat_backup_summary_never)
                    } else {
                        stringResource(R.string.settings_health_backup_old)
                    }
                }
                val vaultText = when (lockState) {
                    is LockState.SetupRequired -> stringResource(R.string.settings_health_needs_setup)
                    is LockState.Locked -> stringResource(R.string.settings_health_vault_locked)
                    is LockState.Unlocked -> stringResource(R.string.settings_health_vault_unlocked)
                }

                SettingsHealthCard(
                    summary = healthSummary,
                    keyboardStatusText = keyboardText,
                    tileStatusText = tileText,
                    backupStatusText = backupText,
                    vaultStatusText = vaultText,
                    onFixKeyboard = onFixKeyboard,
                    onFixTile = onFixTile,
                    onFixBackup = onFixBackup,
                    onFixVault = onFixVault,
                    onFixNotification = onFixNotification,
                )

                val kbSummary = if (captureSettings.autoCaptureEnabled) {
                    stringResource(R.string.settings_auto_save_title) + " • " + keyboardText
                } else {
                    keyboardText
                }
                val themeLabel = when (themeSettings.mode) {
                    ThemeMode.SYSTEM -> stringResource(R.string.theme_mode_system)
                    ThemeMode.LIGHT -> stringResource(R.string.theme_mode_light)
                    ThemeMode.DARK -> stringResource(R.string.theme_mode_dark)
                }
                val lookSummary = "$themeLabel • ${themeSettings.accent.displayName}"
                val privacySummary = "$vaultText • ${stringResource(R.string.settings_autoclear_title)}"
                val dataSummary = "${storageInfo.formattedSize} • " + pluralStringResource(
                    R.plurals.clips_count,
                    storageInfo.totalClips,
                    storageInfo.totalClips,
                )

                SettingsCategoryCard(
                    icon = Icons.Default.Keyboard,
                    title = stringResource(R.string.settings_cat_keyboard_title),
                    summary = kbSummary,
                    onClick = { onOpenCategory(SettingsCategory.KEYBOARD_CAPTURE) },
                )
                SettingsCategoryCard(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.settings_cat_look_title),
                    summary = lookSummary,
                    onClick = { onOpenCategory(SettingsCategory.LOOK_LANGUAGE) },
                )
                SettingsCategoryCard(
                    icon = Icons.Default.Lock,
                    title = stringResource(R.string.settings_cat_privacy_title),
                    summary = privacySummary,
                    onClick = { onOpenCategory(SettingsCategory.PRIVACY_SECURITY) },
                )
                SettingsCategoryCard(
                    icon = Icons.Default.Storage,
                    title = stringResource(R.string.settings_cat_data_title),
                    summary = dataSummary,
                    onClick = { onOpenCategory(SettingsCategory.DATA_STORAGE) },
                )
                SettingsCategoryCard(
                    icon = Icons.Default.Backup,
                    title = stringResource(R.string.settings_cat_backup_title),
                    summary = backupText,
                    onClick = { onOpenCategory(SettingsCategory.BACKUP_RESTORE) },
                )
                SettingsCategoryCard(
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    title = stringResource(R.string.settings_cat_help_title),
                    summary = stringResource(R.string.settings_cat_help_summary),
                    onClick = { onOpenCategory(SettingsCategory.HELP_ABOUT) },
                )
            }
        }
    }
}

private fun formatBackupDate(timestampMs: Long?): String {
    if (timestampMs == null) return ""
    val formatter = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
    return formatter.format(Instant.ofEpochMilli(timestampMs))
}

private fun categoryIcon(category: SettingsCategory) = when (category) {
    SettingsCategory.KEYBOARD_CAPTURE -> Icons.Default.Keyboard
    SettingsCategory.LOOK_LANGUAGE -> Icons.Default.Palette
    SettingsCategory.PRIVACY_SECURITY -> Icons.Default.Lock
    SettingsCategory.DATA_STORAGE -> Icons.Default.Storage
    SettingsCategory.BACKUP_RESTORE -> Icons.Default.Backup
    SettingsCategory.HELP_ABOUT -> Icons.AutoMirrored.Filled.HelpOutline
}

private fun categoryTitleRes(category: SettingsCategory): Int = when (category) {
    SettingsCategory.KEYBOARD_CAPTURE -> R.string.settings_cat_keyboard_title
    SettingsCategory.LOOK_LANGUAGE -> R.string.settings_cat_look_title
    SettingsCategory.PRIVACY_SECURITY -> R.string.settings_cat_privacy_title
    SettingsCategory.DATA_STORAGE -> R.string.settings_cat_data_title
    SettingsCategory.BACKUP_RESTORE -> R.string.settings_cat_backup_title
    SettingsCategory.HELP_ABOUT -> R.string.settings_cat_help_title
}
