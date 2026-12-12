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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.clipvault.app.features.generator.GeneratorMode
import com.clipvault.app.features.generator.GeneratorSheet
import com.clipvault.app.ui.components.StrengthMeter
import com.clipvault.app.ui.components.WindowSecurityEffect
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
fun BackupExportScreen(
    viewModel: BackupViewModel,
    onBackClick: () -> Unit,
    onNavigateToUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.exportUiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSuggestSheet by remember { mutableStateOf(false) }

    WindowSecurityEffect(isSecure = true)

    BackHandler {
        if (state.isExporting) {
            viewModel.requestCancel()
        } else {
            onBackClick()
        }
    }

    val defaultFileName = remember {
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        "clipvault-backup-$today.cvbak"
    }

    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) {
            viewModel.startExport(
                outputStreamOpener = {
                    checkNotNull(context.contentResolver.openOutputStream(uri)) {
                        "Could not open output stream for $uri"
                    }
                },
                verifyInputStreamOpener = {
                    checkNotNull(context.contentResolver.openInputStream(uri)) {
                        "Could not open verification stream for $uri"
                    }
                },
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_export_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.isExporting) viewModel.requestCancel() else onBackClick()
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
            if (state.exportMetadata != null) {
                // Success View
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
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
                        text = stringResource(R.string.backup_export_success_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(
                            R.string.backup_export_success_desc,
                            state.exportMetadata?.clipCount ?: 0,
                            state.exportMetadata?.vaultCount ?: 0,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onBackClick,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.backup_restore_done_button))
                    }
                }
            } else {
                // Form View
                BackupInfoCard()

                Text(
                    text = stringResource(R.string.backup_export_options_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )

                // Option: Include Clips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = state.options.includeClips,
                        onCheckedChange = { checked ->
                            viewModel.onExportOptionsChanged(state.options.copy(includeClips = checked))
                        },
                        enabled = !state.isExporting,
                    )
                    Text(
                        text = stringResource(R.string.backup_export_include_clips, state.activeClipCount),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                // Option: Include Vault
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = state.options.includeVault,
                            onCheckedChange = { checked ->
                                viewModel.onExportOptionsChanged(state.options.copy(includeVault = checked))
                            },
                            enabled = state.isVaultUnlocked && !state.isExporting,
                        )
                        Text(
                            text = stringResource(R.string.backup_export_include_vault, state.vaultEntryCount),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    if (!state.isVaultUnlocked) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 48.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.backup_export_vault_locked_desc),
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

                // Option: Include Trash
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = state.options.includeTrash,
                        onCheckedChange = { checked ->
                            viewModel.onExportOptionsChanged(state.options.copy(includeTrash = checked))
                        },
                        enabled = !state.isExporting,
                    )
                    Text(
                        text = stringResource(R.string.backup_export_include_trash),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                // Option: Include Sensitive Clips
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = state.options.includeSensitiveClips,
                            onCheckedChange = { checked ->
                                viewModel.onExportOptionsChanged(state.options.copy(includeSensitiveClips = checked))
                            },
                            enabled = !state.isExporting,
                        )
                        Text(
                            text = stringResource(R.string.backup_export_include_sensitive),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        text = stringResource(R.string.backup_export_include_sensitive_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 48.dp),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Passphrase Section
                Text(
                    text = stringResource(R.string.backup_export_passphrase_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.backup_export_passphrase_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = state.passphrase,
                    onValueChange = viewModel::onExportPassphraseChanged,
                    label = { Text(stringResource(R.string.backup_export_passphrase_label)) },
                    singleLine = true,
                    enabled = !state.isExporting,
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
                        IconButton(onClick = viewModel::toggleExportPassphraseVisibility) {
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

                val strength = state.strengthResult?.strength
                if (strength != null) {
                    StrengthMeter(
                        strength = strength,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = state.confirmPassphrase,
                    onValueChange = viewModel::onExportConfirmPassphraseChanged,
                    label = { Text(stringResource(R.string.backup_export_confirm_passphrase_label)) },
                    singleLine = true,
                    enabled = !state.isExporting,
                    visualTransformation = if (state.isConfirmVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        IconButton(onClick = viewModel::toggleExportConfirmVisibility) {
                            Icon(
                                imageVector = if (state.isConfirmVisible) {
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { showSuggestSheet = true },
                        enabled = !state.isExporting,
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.backup_export_suggest_passphrase))
                    }
                }

                // Acknowledgment Checkbox
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = state.isAcknowledged,
                        onCheckedChange = viewModel::onAcknowledgementChanged,
                        enabled = !state.isExporting,
                    )
                    Text(
                        text = stringResource(R.string.backup_export_ack_checkbox),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                AnimatedVisibility(visible = state.errorMessage != null) {
                    Text(
                        text = state.errorMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (state.isExporting) {
                    val titleRes = if (state.progress?.stage == BackupStage.VERIFYING) {
                        R.string.backup_export_verifying
                    } else {
                        R.string.backup_export_progress
                    }
                    BackupProgressSection(
                        progress = state.progress,
                        titleRes = titleRes,
                    )
                } else {
                    Button(
                        onClick = { createDocLauncher.launch(defaultFileName) },
                        enabled = state.canExport,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.backup_export_button))
                    }
                }
            }
        }
    }

    if (showSuggestSheet) {
        GeneratorSheet(
            onDismissRequest = { showSuggestSheet = false },
            onSecretSelected = { suggested ->
                viewModel.applySuggestedPassphrase(suggested)
                showSuggestSheet = false
            },
            initialMode = GeneratorMode.PASSPHRASE,
            initialWordCount = 6,
        )
    }

    if (state.showCancelDialog) {
        BackupCancelDialog(
            onConfirm = viewModel::confirmCancel,
            onDismiss = viewModel::dismissCancelDialog,
        )
    }
}

