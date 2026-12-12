package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.ListItemRow
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.components.SectionHeader
import com.clipvault.app.ui.theme.ClipVaultTheme

/**
 * Hub screen grouping secondary features (Stats, Scan, Folders, Backup, Tools, Help)
 * reachable in at most 2 taps without cluttering the 4-tab bottom navigation bar.
 */
@Composable
fun MoreScreen(
    onBackClick: () -> Unit,
    onNavigateToStats: () -> Unit,
    onNavigateToScan: () -> Unit,
    onNavigateToFolders: () -> Unit,
    onNavigateToBackupExport: () -> Unit,
    onNavigateToBackupRestore: () -> Unit,
    onNavigateToTextTools: () -> Unit,
    onNavigateToGenerator: () -> Unit,
    onNavigateToOnboarding: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    ScreenScaffold(
        title = stringResource(R.string.settings_section_more),
        onBackClick = onBackClick,
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = spacing.sm),
        ) {
            SectionHeader(title = stringResource(R.string.settings_section_tools))
            ListItemRow(
                icon = Icons.Default.BarChart,
                title = stringResource(R.string.title_stats),
                subtitle = stringResource(R.string.desc_stats),
                onClick = onNavigateToStats,
            )
            ListItemRow(
                icon = Icons.Default.DocumentScanner,
                title = stringResource(R.string.title_scan),
                subtitle = stringResource(R.string.settings_tools_scan_desc),
                onClick = onNavigateToScan,
            )
            ListItemRow(
                icon = Icons.Default.Folder,
                title = stringResource(R.string.title_folders),
                subtitle = stringResource(R.string.desc_folders),
                onClick = onNavigateToFolders,
            )
            ListItemRow(
                icon = Icons.Default.Build,
                title = stringResource(R.string.title_text_tools),
                subtitle = stringResource(R.string.desc_text_tools),
                onClick = onNavigateToTextTools,
            )
            ListItemRow(
                icon = Icons.Default.Key,
                title = stringResource(R.string.title_generator),
                subtitle = stringResource(R.string.desc_generator),
                onClick = onNavigateToGenerator,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            SectionHeader(title = stringResource(R.string.settings_section_backup))
            ListItemRow(
                icon = Icons.Default.Backup,
                title = stringResource(R.string.settings_backup_create_title),
                subtitle = stringResource(R.string.settings_backup_last_never),
                onClick = onNavigateToBackupExport,
            )
            ListItemRow(
                icon = Icons.Default.Restore,
                title = stringResource(R.string.settings_backup_restore_title),
                subtitle = stringResource(R.string.settings_backup_restore_desc),
                onClick = onNavigateToBackupRestore,
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs))

            ListItemRow(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                title = stringResource(R.string.settings_replay_onboarding_title),
                subtitle = stringResource(R.string.settings_replay_onboarding_desc),
                onClick = onNavigateToOnboarding,
            )
        }
    }
}
