package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.features.clips.MaintenanceResult
import com.clipvault.app.ui.components.ConfirmDialog
import com.clipvault.app.ui.components.ScreenScaffold
import com.clipvault.app.ui.components.SectionHeader
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.flow.Flow

@Composable
@Suppress("LongMethod", "LongParameterList")
fun SettingsDataStorageScreen(
    retentionSettings: RetentionSettings,
    storageInfo: StorageInfo,
    historyPreview: HistoryChangePreview?,
    isClearingAllData: Boolean,
    cleanupResultFlow: Flow<MaintenanceResult>?,
    clearAllDataEvents: Flow<ClearAllDataEvent>?,
    resetEvents: Flow<SettingsCategory>?,
    onBackClick: () -> Unit,
    onTrashRetentionChange: (TrashRetention) -> Unit,
    onRequestHistoryRetentionChange: (HistoryRetention) -> Unit,
    onConfirmHistoryRetentionChange: (HistoryRetention) -> Unit,
    onDismissHistoryPreview: () -> Unit,
    onAutoDeleteExpiredChange: (Boolean) -> Unit,
    onEmptyTrash: () -> Unit,
    onRunCleanupNow: () -> Unit,
    onClearCache: () -> Unit,
    onClearRememberedTemplates: () -> Unit,
    onClearHistory: () -> Unit,
    onClearAllData: () -> Unit,
    onCreateBackupFirst: () -> Unit,
    onDataClearedRestartToOnboarding: () -> Unit,
    onResetDefaults: () -> Unit,
    onUndoReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showTrashDialog by remember { mutableStateOf(false) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showClearTemplatesConfirm by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    SettingsResetSnackbarEffect(
        targetCategory = SettingsCategory.DATA_STORAGE,
        resetEvents = resetEvents,
        snackbarHostState = snackbarHostState,
        onUndo = onUndoReset,
    )

    LaunchedEffect(cleanupResultFlow) {
        cleanupResultFlow?.collect { result ->
            snackbarHostState.showSnackbar(
                context.getString(
                    R.string.msg_cleanup_result,
                    result.expiredDeleted,
                    result.trashDeleted,
                    result.historyTrashed,
                ),
            )
        }
    }

    LaunchedEffect(clearAllDataEvents) {
        clearAllDataEvents?.collect { event ->
            when (event) {
                is ClearAllDataEvent.Success -> {
                    showClearAllConfirm = false
                    onDataClearedRestartToOnboarding()
                }
                is ClearAllDataEvent.Failure -> {
                    showClearAllConfirm = false
                    snackbarHostState.showSnackbar(context.getString(event.messageResId))
                }
            }
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.settings_cat_data_title),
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
            SectionHeader(title = stringResource(R.string.settings_section_storage))
            val historyLabel = when (retentionSettings.historyRetention) {
                HistoryRetention.FOREVER -> stringResource(R.string.history_retention_forever)
                HistoryRetention.DAYS_30 -> stringResource(R.string.history_retention_days_30)
                HistoryRetention.DAYS_90 -> stringResource(R.string.history_retention_days_90)
                HistoryRetention.DAYS_180 -> stringResource(R.string.history_retention_days_180)
                HistoryRetention.DAYS_365 -> stringResource(R.string.history_retention_days_365)
            }
            SettingRowItem(
                icon = Icons.Default.History,
                title = stringResource(R.string.settings_history_retention_title),
                helperText = stringResource(R.string.settings_history_retention_helper),
                currentValue = historyLabel,
                onClick = { showHistoryDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.Schedule,
                title = stringResource(R.string.settings_auto_delete_expired_title),
                helperText = stringResource(R.string.settings_auto_delete_expired_desc),
                isRecommended = true,
                trailing = { Switch(checked = retentionSettings.autoDeleteExpired, onCheckedChange = onAutoDeleteExpiredChange) },
                onClick = { onAutoDeleteExpiredChange(!retentionSettings.autoDeleteExpired) },
            )
            val trashLabel = when (retentionSettings.trashRetention) {
                TrashRetention.DAYS_7 -> stringResource(R.string.retention_days_7)
                TrashRetention.DAYS_30 -> stringResource(R.string.retention_days_30)
                TrashRetention.DAYS_90 -> stringResource(R.string.retention_days_90)
                TrashRetention.NEVER -> stringResource(R.string.retention_never)
            }
            SettingRowItem(
                icon = Icons.Default.DeleteSweep,
                title = stringResource(R.string.settings_trash_retention_title),
                helperText = stringResource(R.string.settings_trash_retention_helper),
                isRecommended = retentionSettings.trashRetention == TrashRetention.DAYS_30,
                currentValue = trashLabel,
                onClick = { showTrashDialog = true },
            )
            SettingRowItem(
                icon = Icons.Default.Storage,
                title = stringResource(R.string.settings_storage_used_title),
                helperText = stringResource(
                    R.string.settings_storage_breakdown_desc,
                    storageInfo.formattedSize,
                    formatByteSize(storageInfo.cacheBytes),
                    formatByteSize(storageInfo.tessdataBytes),
                    pluralStringResource(R.plurals.clips_count, storageInfo.totalClips, storageInfo.totalClips),
                ),
                onClick = {},
            )
            SettingRowItem(
                icon = Icons.Default.CleaningServices,
                title = stringResource(R.string.settings_clear_cache_title),
                helperText = stringResource(R.string.settings_clear_cache_helper),
                currentValue = formatByteSize(storageInfo.cacheBytes),
                onClick = { showClearCacheConfirm = true },
            )
            SettingRowItem(
                icon = Icons.Default.DeleteSweep,
                title = stringResource(R.string.settings_clear_remembered_templates_title),
                helperText = stringResource(R.string.settings_clear_remembered_templates_desc),
                onClick = { showClearTemplatesConfirm = true },
            )
            SettingRowItem(
                icon = Icons.Default.DeleteForever,
                title = stringResource(R.string.settings_empty_trash_title),
                helperText = if (storageInfo.trashClips > 0) {
                    pluralStringResource(R.plurals.clips_count, storageInfo.trashClips, storageInfo.trashClips)
                } else {
                    stringResource(R.string.settings_empty_trash_desc)
                },
                onClick = { if (storageInfo.trashClips > 0) showEmptyTrashConfirm = true },
            )
            SettingRowItem(
                icon = Icons.Default.CleaningServices,
                title = stringResource(R.string.settings_run_cleanup_title),
                helperText = stringResource(R.string.settings_run_cleanup_desc),
                onClick = onRunCleanupNow,
            )
            SettingRowItem(
                icon = Icons.Default.DeleteSweep,
                title = stringResource(R.string.settings_clear_history_title),
                helperText = stringResource(R.string.settings_clear_history_desc),
                onClick = { showClearHistoryConfirm = true },
            )

            ResetToDefaultsButton(onClick = { showResetConfirm = true })

            HorizontalDivider(modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm))
            SectionHeader(
                title = stringResource(R.string.settings_danger_zone),
            )
            SettingRowItem(
                icon = Icons.Default.DeleteForever,
                title = stringResource(R.string.settings_clear_all_data_title),
                helperText = stringResource(R.string.settings_clear_all_data_desc),
                isDestructive = true,
                onClick = { showClearAllConfirm = true },
            )
        }
    }

    if (showHistoryDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_history_retention_title),
            options = listOf(
                RadioDialogOption(HistoryRetention.FOREVER, stringResource(R.string.history_retention_forever)),
                RadioDialogOption(HistoryRetention.DAYS_30, stringResource(R.string.history_retention_days_30)),
                RadioDialogOption(HistoryRetention.DAYS_90, stringResource(R.string.history_retention_days_90)),
                RadioDialogOption(HistoryRetention.DAYS_180, stringResource(R.string.history_retention_days_180)),
                RadioDialogOption(HistoryRetention.DAYS_365, stringResource(R.string.history_retention_days_365)),
            ),
            selected = retentionSettings.historyRetention,
            onSelect = { onRequestHistoryRetentionChange(it); showHistoryDialog = false },
            onDismiss = { showHistoryDialog = false },
        )
    }
    if (showTrashDialog) {
        RadioOptionDialog(
            title = stringResource(R.string.settings_trash_retention_title),
            options = listOf(
                RadioDialogOption(TrashRetention.DAYS_7, stringResource(R.string.retention_days_7)),
                RadioDialogOption(TrashRetention.DAYS_30, stringResource(R.string.retention_days_30)),
                RadioDialogOption(TrashRetention.DAYS_90, stringResource(R.string.retention_days_90)),
                RadioDialogOption(TrashRetention.NEVER, stringResource(R.string.retention_never)),
            ),
            selected = retentionSettings.trashRetention,
            onSelect = { onTrashRetentionChange(it); showTrashDialog = false },
            onDismiss = { showTrashDialog = false },
        )
    }
    historyPreview?.let { preview ->
        val previewLabel = when (preview.retention) {
            HistoryRetention.FOREVER -> stringResource(R.string.history_retention_forever)
            HistoryRetention.DAYS_30 -> stringResource(R.string.history_retention_days_30)
            HistoryRetention.DAYS_90 -> stringResource(R.string.history_retention_days_90)
            HistoryRetention.DAYS_180 -> stringResource(R.string.history_retention_days_180)
            HistoryRetention.DAYS_365 -> stringResource(R.string.history_retention_days_365)
        }
        ConfirmDialog(
            title = stringResource(R.string.dialog_history_retention_confirm_title),
            message = stringResource(R.string.dialog_history_retention_confirm_message, previewLabel, preview.affectedCount),
            confirmLabel = stringResource(R.string.action_trash),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = { onConfirmHistoryRetentionChange(preview.retention) },
            onDismiss = onDismissHistoryPreview,
        )
    }
    if (showEmptyTrashConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.dialog_empty_trash_title),
            message = stringResource(R.string.dialog_empty_trash_count_message, storageInfo.trashClips),
            confirmLabel = stringResource(R.string.action_empty_trash),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = { onEmptyTrash(); showEmptyTrashConfirm = false },
            onDismiss = { showEmptyTrashConfirm = false },
        )
    }
    if (showClearCacheConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.settings_clear_cache_title),
            message = stringResource(R.string.settings_clear_cache_confirm_message),
            confirmLabel = stringResource(R.string.settings_clear_cache_action),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = { onClearCache(); showClearCacheConfirm = false },
            onDismiss = { showClearCacheConfirm = false },
        )
    }
    if (showClearTemplatesConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.settings_clear_remembered_templates_title),
            message = stringResource(R.string.settings_clear_remembered_templates_confirm_message),
            confirmLabel = stringResource(R.string.action_clear),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = { onClearRememberedTemplates(); showClearTemplatesConfirm = false },
            onDismiss = { showClearTemplatesConfirm = false },
        )
    }
    if (showClearHistoryConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.settings_clear_history_title),
            message = stringResource(R.string.settings_clear_history_confirm),
            confirmLabel = stringResource(R.string.action_clear),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = { onClearHistory(); showClearHistoryConfirm = false },
            onDismiss = { showClearHistoryConfirm = false },
        )
    }
    if (showClearAllConfirm) {
        ClearAllDataDialog(
            isClearing = isClearingAllData,
            onCreateBackupFirst = onCreateBackupFirst,
            onConfirmClearAll = onClearAllData,
            onDismiss = { showClearAllConfirm = false },
        )
    }
    if (showResetConfirm) {
        ResetDefaultsConfirmDialog(
            onConfirm = { showResetConfirm = false; onResetDefaults() },
            onDismiss = { showResetConfirm = false },
        )
    }
}
