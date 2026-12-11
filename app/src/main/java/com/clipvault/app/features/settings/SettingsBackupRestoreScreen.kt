package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Restore
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.clipvault.app.R
import com.clipvault.app.data.local.BackupMetadata
import com.clipvault.app.ui.components.BannerTone
import com.clipvault.app.ui.components.InfoBanner
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.theme.ClipVaultTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
