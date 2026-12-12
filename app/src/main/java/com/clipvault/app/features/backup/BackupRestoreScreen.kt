package com.clipvault.app.features.backup

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.WindowSecurityEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod", "ThrowsCount")
fun BackupRestoreScreen(
    viewModel: BackupViewModel,
    onBackClick: () -> Unit,
    onNavigateToUnlock: () -> Unit,
    onNavigateToExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.restoreUiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    WindowSecurityEffect(isSecure = true)

    BackHandler {
        if (state.step == RestoreStep.RESTORING) {
            viewModel.requestCancel()
        } else if (state.step == RestoreStep.COMPLETED) {
            viewModel.resetRestoreFlow()
            onBackClick()
        } else if (state.step != RestoreStep.PICK_FILE) {
            viewModel.resetRestoreFlow()
        } else {
            onBackClick()
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.onFilePicked(uri, context)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_restore_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.step == RestoreStep.RESTORING) {
                                viewModel.requestCancel()
                            } else if (state.step == RestoreStep.COMPLETED) {
                                viewModel.resetRestoreFlow()
                                onBackClick()
                            } else if (state.step != RestoreStep.PICK_FILE) {
                                viewModel.resetRestoreFlow()
                            } else {
                                onBackClick()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (state.step) {
                RestoreStep.PICK_FILE -> {
                    BackupInfoCard()
                    Spacer(modifier = Modifier.height(16.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Button(
                            onClick = { openDocLauncher.launch(arrayOf("application/octet-stream", "*/*")) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.backup_restore_pick_button))
                        }
                    }
                }

                RestoreStep.ENTER_PASSPHRASE -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.selectedFileName.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = formatFileSize(state.selectedFileSize),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = { openDocLauncher.launch(arrayOf("application/octet-stream", "*/*")) },
                            ) {
                                Text(stringResource(R.string.backup_restore_change_file_button))
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.backup_restore_passphrase_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.backup_restore_passphrase_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedTextField(
                        value = state.passphrase,
                        onValueChange = viewModel::onRestorePassphraseChanged,
                        label = { Text(stringResource(R.string.backup_export_passphrase_label)) },
                        singleLine = true,
                        enabled = !state.isDeriving,
                        visualTransformation = if (state.isPassphraseVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                        keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                        trailingIcon = {
                            IconButton(onClick = viewModel::toggleRestorePassphraseVisibility) {
                                Icon(
                                    imageVector = if (state.isPassphraseVisible) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = null,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    AnimatedVisibility(visible = state.errorMessage != null) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    if (state.isDeriving) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text(
                                text = stringResource(R.string.backup_restore_deriving),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                val uri = state.selectedFileUri ?: return@Button
                                viewModel.unlockAndPreview {
                                    checkNotNull(context.contentResolver.openInputStream(uri)) {
                                        "Could not open input stream"
                                    }
                                }
                            },
                            enabled = state.passphrase.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.backup_restore_unlock_button))
                        }
                    }
                }

                RestoreStep.PREVIEW -> {
                    state.preview?.let { preview ->
                        BackupPreviewCard(preview = preview)

                        Text(
                            text = stringResource(R.string.backup_restore_parts_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )

                        // Part: Clips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = state.parts.includeClips,
                                onCheckedChange = { checked ->
                                    viewModel.onRestorePartsChanged(state.parts.copy(includeClips = checked))
                                },
                                enabled = preview.clipCount > 0,
                            )
                            Text(
                                text = stringResource(R.string.backup_restore_part_clips, preview.clipCount),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }

                        // Part: Vault
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = state.parts.includeVault,
                                    onCheckedChange = { checked ->
                                        viewModel.onRestorePartsChanged(state.parts.copy(includeVault = checked))
                                    },
                                    enabled = preview.vaultCount > 0 && state.isVaultUnlocked,
                                )
                                Text(
                                    text = stringResource(R.string.backup_restore_part_vault, preview.vaultCount),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            if (preview.vaultCount > 0 && !state.isVaultUnlocked) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 48.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.backup_restore_vault_locked_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(
                                        onClick = onNavigateToUnlock,
                                        modifier = Modifier.height(36.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Text(
                                            text = stringResource(R.string.backup_export_vault_unlock_action),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = stringResource(R.string.backup_restore_mode_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )

                        // Mode: Merge
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = state.mode == RestoreMode.MERGE,
                                    onClick = { viewModel.onRestoreModeChanged(RestoreMode.MERGE) },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = state.mode == RestoreMode.MERGE,
                                onClick = { viewModel.onRestoreModeChanged(RestoreMode.MERGE) },
                            )
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.backup_restore_mode_merge),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = stringResource(R.string.backup_restore_mode_merge_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Mode: Replace
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = state.mode == RestoreMode.REPLACE,
                                    onClick = { viewModel.onRestoreModeChanged(RestoreMode.REPLACE) },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = state.mode == RestoreMode.REPLACE,
                                onClick = { viewModel.onRestoreModeChanged(RestoreMode.REPLACE) },
                            )
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.backup_restore_mode_replace),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = stringResource(R.string.backup_restore_mode_replace_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        AnimatedVisibility(visible = state.errorMessage != null) {
                            Text(
                                text = state.errorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        Button(
                            onClick = {
                                val uri = state.selectedFileUri ?: return@Button
                                viewModel.requestStartRestore {
                                    checkNotNull(context.contentResolver.openInputStream(uri)) {
                                        "Could not open input stream"
                                    }
                                }
                            },
                            enabled = state.canRestore,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.backup_restore_button))
                        }
                    }
                }

                RestoreStep.RESTORING -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        BackupProgressSection(
                            progress = state.progress,
                            titleRes = R.string.backup_restore_progress,
                        )
                    }
                }

                RestoreStep.COMPLETED -> {
                    state.summary?.let { summary ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.backup_restore_success_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (summary.clipsAdded > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_clips_added, summary.clipsAdded))
                                    }
                                    if (summary.clipsMerged > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_clips_merged, summary.clipsMerged))
                                    }
                                    if (summary.clipsSkipped > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_clips_skipped, summary.clipsSkipped))
                                    }
                                    if (summary.pinsLimited > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_pins_limited, summary.pinsLimited))
                                    }
                                    if (summary.expiredSkipped > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_expired_skipped,
                                                summary.expiredSkipped,
                                            ))
                                    }
                                    if (summary.vaultAdded > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_vault_added, summary.vaultAdded))
                                    }
                                    if (summary.vaultSkipped > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_vault_skipped, summary.vaultSkipped))
                                    }
                                    if (summary.vaultRenamed > 0) {
                                        Text(
                                            stringResource(
                                                R.string.backup_restore_summary_vault_renamed, summary.vaultRenamed))
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    viewModel.resetRestoreFlow()
                                    onBackClick()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.backup_restore_done_button))
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showReplaceConfirmDialog) {
        BackupReplaceConfirmDialog(
            activeClips = state.activeClipCount,
            activeVault = state.vaultEntryCount,
            confirmInput = state.replaceConfirmInput,
            onInputChange = viewModel::onReplaceConfirmInputChanged,
            onConfirm = {
                val uri = state.selectedFileUri ?: return@BackupReplaceConfirmDialog
                viewModel.confirmReplaceAndRestore {
                    checkNotNull(context.contentResolver.openInputStream(uri)) {
                        "Could not open input stream"
                    }
                }
            },
            onDismiss = viewModel::dismissReplaceDialog,
            onBackupFirst = onNavigateToExport,
        )
    }

    if (state.showCancelDialog) {
        BackupCancelDialog(
            onConfirm = viewModel::confirmCancel,
            onDismiss = viewModel::dismissCancelDialog,
        )
    }
}

