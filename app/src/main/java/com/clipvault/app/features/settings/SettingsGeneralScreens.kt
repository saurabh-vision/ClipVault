package com.clipvault.app.features.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.launchSafely
import com.clipvault.app.data.local.BackupMetadata
import com.clipvault.app.ui.components.BannerTone
import com.clipvault.app.ui.components.InfoBanner
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.components.ThemeSettingsSection
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsLookLanguageScreen(
    themeSettings: ThemeSettings,
    resetEvents: Flow<SettingsCategory>?,
    onBackClick: () -> Unit,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentSource) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onUndoReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    SettingsResetSnackbarEffect(
        targetCategory = SettingsCategory.LOOK_LANGUAGE,
        resetEvents = resetEvents,
        snackbarHostState = snackbarHostState,
        onUndo = onUndoReset,
    )

    ScreenScaffold(
        title = stringResource(R.string.settings_cat_look_title),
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
            val modeLabel = when (themeSettings.mode) {
                ThemeMode.SYSTEM -> stringResource(R.string.theme_mode_system)
                ThemeMode.LIGHT -> stringResource(R.string.theme_mode_light)
                ThemeMode.DARK -> stringResource(R.string.theme_mode_dark)
            }
            SettingRowItem(
                icon = Icons.Default.Palette,
                title = stringResource(R.string.settings_theme_title),
                helperText = stringResource(R.string.settings_theme_subtitle),
                currentValue = "$modeLabel • ${themeSettings.accent.displayName}",
                isRecommended = themeSettings.mode == ThemeMode.SYSTEM,
                onClick = { showThemeSheet = true },
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingRowItem(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.pref_language),
                    helperText = stringResource(R.string.pref_language_subtitle),
                    currentValue = Locale.getDefault().displayLanguage,
                    onClick = {
                        val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.launchSafely(intent)
                    },
                )
            }

            ResetToDefaultsButton(onClick = { showResetConfirm = true })
        }
    }

    if (showThemeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showThemeSheet = false },
            sheetState = sheetState,
        ) {
            ThemeSettingsSection(
                settings = themeSettings,
                onModeChange = onModeChange,
                onAccentChange = onAccentChange,
                onAmoledChange = onAmoledChange,
                onHighContrastChange = onHighContrastChange,
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.md),
            )
        }
    }

    if (showResetConfirm) {
        ResetDefaultsConfirmDialog(
            onConfirm = { showResetConfirm = false; onResetDefaults() },
            onDismiss = { showResetConfirm = false },
        )
    }
}

@Composable
fun SettingsBackupRestoreScreen(
    lastBackupMetadata: BackupMetadata?,
    shouldShowBackupBanner: Boolean,
    onBackClick: () -> Unit,
    onCreateBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    onVaultImportClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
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

    ScreenScaffold(
        title = stringResource(R.string.settings_cat_backup_title),
        onBackClick = onBackClick,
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
            if (shouldShowBackupBanner) {
                InfoBanner(
                    message = stringResource(R.string.settings_backup_reminder_banner),
                    tone = BannerTone.WARNING,
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                )
            }

            SettingRowItem(
                icon = Icons.Default.Backup,
                title = stringResource(R.string.settings_backup_create_title),
                helperText = stringResource(R.string.settings_backup_create_helper),
                currentValue = lastBackupLabel,
                isRecommended = true,
                onClick = onCreateBackupClick,
            )

            SettingRowItem(
                icon = Icons.Default.Restore,
                title = stringResource(R.string.settings_backup_restore_title),
                helperText = stringResource(R.string.settings_backup_restore_desc),
                onClick = onRestoreBackupClick,
            )

            SettingRowItem(
                icon = Icons.Default.FileDownload,
                title = stringResource(R.string.settings_vault_import_title),
                helperText = stringResource(R.string.settings_vault_import_desc),
                onClick = onVaultImportClick,
            )

            SettingRowItem(
                icon = Icons.Default.NotificationsActive,
                title = stringResource(R.string.settings_backup_reminder_title),
                helperText = stringResource(
                    if (shouldShowBackupBanner) {
                        R.string.settings_backup_reminder_status_on
                    } else {
                        R.string.settings_backup_reminder_status_off
                    },
                ),
                onClick = {},
            )
        }
    }
}
