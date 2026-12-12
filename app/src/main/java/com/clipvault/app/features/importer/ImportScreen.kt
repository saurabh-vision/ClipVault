package com.clipvault.app.features.importer

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultViewModel
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.components.WindowSecurityEffect

@Composable
fun ImportRoute(
    onBackClick: () -> Unit,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ImportViewModel = hiltViewModel(),
    vaultViewModel: VaultViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lockState by vaultViewModel.lockState.collectAsStateWithLifecycle()
    val securitySettings by vaultViewModel.securitySettings.collectAsStateWithLifecycle()

    WindowSecurityEffect(
        isSecure = true,
        blockGlobally = securitySettings.blockScreenshotsGlobally,
    )

    DisposableEffect(Unit) {
        vaultViewModel.setVaultScreenVisible(true)
        onDispose {
            vaultViewModel.setVaultScreenVisible(false)
        }
    }

    LaunchedEffect(lockState) {
        if (lockState is LockState.Locked || lockState is LockState.SetupRequired) {
            viewModel.wipeEphemeralState()
            onLocked()
        }
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.onSafUriSelected(uri)
        }
    }

    BackHandler(enabled = uiState.step != ImportStep.CHOOSE_SOURCE) {
        if (viewModel.navigateBackStep()) {
            onBackClick()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        vaultViewModel.onUserInteraction()
                    }
                }
            },
    ) {
        ImportScreen(
            uiState = uiState,
            onBack = {
                if (viewModel.navigateBackStep()) {
                    onBackClick()
                }
            },
            onSelectSource = viewModel::selectSource,
            onFormatOverrideChanged = viewModel::onFormatOverrideChanged,
            onChooseFile = { openFileLauncher.launch(arrayOf("*/*")) },
            onMigrationTextChanged = viewModel::onMigrationTextChanged,
            onToggleMigrationVisibility = viewModel::toggleShowMigrationText,
            onPasteClipboard = viewModel::pasteMigrationFromClipboard,
            onAnalyzeMigration = viewModel::analyzeMigrationInput,
            onUpdateColumnMapping = viewModel::updateColumnMapping,
            onConfirmColumnMapping = viewModel::confirmColumnMapping,
            onUpdateOptions = viewModel::updateImportOptions,
            onStartImport = viewModel::startImport,
            onSwitchFormatFromPreview = { viewModel.navigateBackStep() },
            onRequestCancel = viewModel::requestCancelImport,
            onDismissCancelDialog = viewModel::dismissCancelImportDialog,
            onConfirmCancelDialog = viewModel::confirmCancelImport,
            onPromptDeleteFile = viewModel::promptDeleteOriginalFile,
            onDismissDeleteFile = viewModel::dismissDeleteOriginalFileDialog,
            onConfirmDeleteFile = viewModel::confirmDeleteOriginalFile,
            onDone = {
                viewModel.wipeEphemeralState()
                onBackClick()
            },
            onDismissBanner = viewModel::dismissBanner,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(
    uiState: ImportUiState,
    onBack: () -> Unit,
    onSelectSource: (ImportSource) -> Unit,
    onFormatOverrideChanged: (ImportFormat?) -> Unit,
    onChooseFile: () -> Unit,
    onMigrationTextChanged: (String) -> Unit,
    onToggleMigrationVisibility: () -> Unit,
    onPasteClipboard: () -> Unit,
    onAnalyzeMigration: () -> Unit,
    onUpdateColumnMapping: (Int, GenericFieldTarget) -> Unit,
    onConfirmColumnMapping: () -> Unit,
    onUpdateOptions: ((ImportOptions) -> ImportOptions) -> Unit,
    onStartImport: () -> Unit,
    onSwitchFormatFromPreview: () -> Unit,
    onRequestCancel: () -> Unit,
    onDismissCancelDialog: () -> Unit,
    onConfirmCancelDialog: () -> Unit,
    onPromptDeleteFile: () -> Unit,
    onDismissDeleteFile: () -> Unit,
    onConfirmDeleteFile: () -> Unit,
    onDone: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_screen_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
                .padding(innerPadding),
        ) {
            OfflineBadgeHeader()
            uiState.messageBanner?.let { banner ->
                ImportBannerCard(banner = banner, onDismiss = onDismissBanner)
            }
            uiState.error?.let { err ->
                ImportErrorCard(error = err)
            }

            when (uiState.step) {
                ImportStep.CHOOSE_SOURCE -> ChooseSourceStep(onSelectSource = onSelectSource)
                ImportStep.PROVIDE_INPUT -> ProvideInputStep(
                    uiState = uiState,
                    onFormatOverrideChanged = onFormatOverrideChanged,
                    onChooseFile = onChooseFile,
                    onMigrationTextChanged = onMigrationTextChanged,
                    onToggleMigrationVisibility = onToggleMigrationVisibility,
                    onPasteClipboard = onPasteClipboard,
                    onAnalyzeMigration = onAnalyzeMigration,
                    onCancelAnalyze = onRequestCancel,
                )
                ImportStep.MAP_COLUMNS -> MapColumnsStep(
                    uiState = uiState,
                    onUpdateMapping = onUpdateColumnMapping,
                    onContinue = onConfirmColumnMapping,
                )
                ImportStep.PREVIEW -> PreviewStep(
                    uiState = uiState,
                    onUpdateOptions = onUpdateOptions,
                    onSwitchFormat = onSwitchFormatFromPreview,
                    onStartImport = onStartImport,
                )
                ImportStep.IMPORTING -> ImportingStep(
                    uiState = uiState,
                    onRequestCancel = onRequestCancel,
                )
                ImportStep.RESULT -> ResultStep(
                    uiState = uiState,
                    onPromptDeleteFile = onPromptDeleteFile,
                    onDone = onDone,
                )
            }
        }
    }

    if (uiState.showCancelConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissCancelDialog,
            title = { Text(stringResource(R.string.import_cancel_dialog_title)) },
            text = { Text(stringResource(R.string.import_cancel_dialog_body)) },
            confirmButton = {
                TextButton(
                    onClick = onConfirmCancelDialog,
                    modifier = Modifier.testTag("import_cancel_confirm_btn"),
                ) {
                    Text(
                        text = stringResource(R.string.import_cancel_dialog_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissCancelDialog) {
                    Text(stringResource(R.string.import_cancel_dialog_continue))
                }
            },
        )
    }

    if (uiState.showDeleteFileConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissDeleteFile,
            title = { Text(stringResource(R.string.import_delete_confirm_title)) },
            text = { Text(stringResource(R.string.import_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = onConfirmDeleteFile,
                    modifier = Modifier.testTag("import_delete_confirm_btn"),
                ) {
                    Text(
                        text = stringResource(R.string.import_delete_confirm_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDeleteFile) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun OfflineBadgeHeader() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = stringResource(R.string.import_offline_badge),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ImportBannerCard(
    banner: ImportBanner,
    onDismiss: () -> Unit,
) {
    val textRes = when (banner) {
        ImportBanner.CLIPBOARD_EMPTY -> R.string.import_banner_clipboard_empty
        ImportBanner.CLIPBOARD_PASTED -> R.string.import_banner_clipboard_pasted
        ImportBanner.IMPORT_CANCELLED -> R.string.import_banner_cancelled
        ImportBanner.PROCESS_DEATH_RESET -> R.string.import_banner_process_reset
        ImportBanner.NO_COLUMNS_MAPPED -> R.string.import_banner_no_columns
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(textRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    }
}

@Composable
private fun ImportErrorCard(error: ImportError) {
    val msgRes = when (error) {
        ImportError.UNSUPPORTED_FORMAT -> R.string.import_error_unsupported_kdbx_or_format
        ImportError.ENCRYPTED_EXPORT_NOT_SUPPORTED -> R.string.import_error_encrypted_export
        ImportError.INVALID_ENCODING -> R.string.import_error_invalid_encoding
        ImportError.MALFORMED -> R.string.import_error_malformed
        ImportError.TOO_LARGE -> R.string.import_error_too_large
        ImportError.TOO_MANY_ENTRIES -> R.string.import_error_too_many_entries
        ImportError.EMPTY -> R.string.import_error_empty
        ImportError.UNKNOWN -> R.string.import_error_unknown
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("import_error_card")
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = stringResource(msgRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun ChooseSourceStep(
    onSelectSource: (ImportSource) -> Unit,
) {
    val sources = listOf(
        SourceOption(
            source = ImportSource.BITWARDEN,
            titleRes = R.string.import_source_bitwarden_title,
            descRes = R.string.import_source_bitwarden_desc,
            icon = Icons.Filled.Security,
            tag = "import_source_bitwarden",
        ),
        SourceOption(
            source = ImportSource.CHROME_FAMILY,
            titleRes = R.string.import_source_chrome_title,
            descRes = R.string.import_source_chrome_desc,
            icon = Icons.Filled.Key,
            tag = "import_source_chrome",
        ),
        SourceOption(
            source = ImportSource.FIREFOX,
            titleRes = R.string.import_source_firefox_title,
            descRes = R.string.import_source_firefox_desc,
            icon = Icons.Filled.Key,
            tag = "import_source_firefox",
        ),
        SourceOption(
            source = ImportSource.KEEPASS,
            titleRes = R.string.import_source_keepass_title,
            descRes = R.string.import_source_keepass_desc,
            icon = Icons.Filled.FolderOpen,
            tag = "import_source_keepass",
        ),
        SourceOption(
            source = ImportSource.GOOGLE_AUTHENTICATOR,
            titleRes = R.string.import_source_ga_title,
            descRes = R.string.import_source_ga_desc,
            icon = Icons.Filled.Lock,
            tag = "import_source_ga",
        ),
        SourceOption(
            source = ImportSource.GENERIC_CSV,
            titleRes = R.string.import_source_generic_title,
            descRes = R.string.import_source_generic_desc,
            icon = Icons.Filled.TableChart,
            tag = "import_source_generic",
        ),
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text(
                text = stringResource(R.string.import_choose_source_heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        items(sources, key = { it.source.name }) { item ->
            OutlinedCard(
                onClick = { onSelectSource(item.source) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .testTag(item.tag),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(item.titleRes),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(item.descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvideInputStep(
    uiState: ImportUiState,
    onFormatOverrideChanged: (ImportFormat?) -> Unit,
    onChooseFile: () -> Unit,
    onMigrationTextChanged: (String) -> Unit,
    onToggleMigrationVisibility: () -> Unit,
    onPasteClipboard: () -> Unit,
    onAnalyzeMigration: () -> Unit,
    onCancelAnalyze: () -> Unit,
) {
    val source = uiState.selectedSource ?: ImportSource.GENERIC_CSV
    val guideRes = when (source) {
        ImportSource.BITWARDEN -> R.string.import_guide_bitwarden
        ImportSource.CHROME_FAMILY -> R.string.import_guide_chrome
        ImportSource.FIREFOX -> R.string.import_guide_firefox
        ImportSource.KEEPASS -> R.string.import_guide_keepass
        ImportSource.GOOGLE_AUTHENTICATOR -> R.string.import_guide_ga
        ImportSource.GENERIC_CSV -> R.string.import_guide_generic
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(guideRes),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        if (source == ImportSource.GOOGLE_AUTHENTICATOR) {
            item {
                OutlinedTextField(
                    value = uiState.migrationTextInput,
                    onValueChange = onMigrationTextChanged,
                    label = { Text(stringResource(R.string.import_ga_input_label)) },
                    placeholder = { Text(stringResource(R.string.import_ga_input_placeholder)) },
                    visualTransformation = if (uiState.showMigrationText) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                    ),
                    trailingIcon = {
                        IconButton(onClick = onToggleMigrationVisibility) {
                            Icon(
                                imageVector = if (uiState.showMigrationText) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = stringResource(R.string.import_ga_toggle_visibility),
                            )
                        }
                    },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_ga_input"),
                )
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = onPasteClipboard,
                        enabled = !uiState.isAnalyzing,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("import_ga_paste_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.import_ga_paste_clipboard))
                    }
                    Button(
                        onClick = onAnalyzeMigration,
                        enabled = !uiState.isAnalyzing && uiState.migrationTextInput.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("import_ga_analyze_btn"),
                    ) {
                        Text(stringResource(R.string.import_ga_analyze_action))
                    }
                }
            }
        } else {
            item {
                if (uiState.selectedFileName != null) {
                    Text(
                        text = stringResource(R.string.import_selected_file, uiState.selectedFileName),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = onChooseFile,
                    enabled = !uiState.isAnalyzing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("import_choose_file_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (uiState.hasSelectedDocument) {
                                R.string.import_action_change_file
                            } else {
                                R.string.import_action_choose_file
                            },
                        ),
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.import_format_override_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.height(6.dp))
                val fileFormats = listOf<ImportFormat?>(
                    null,
                    ImportFormat.BITWARDEN_JSON,
                    ImportFormat.BITWARDEN_CSV,
                    ImportFormat.CHROME_CSV,
                    ImportFormat.FIREFOX_CSV,
                    ImportFormat.KEEPASS_XML,
                    ImportFormat.KEEPASSXC_CSV,
                    ImportFormat.GENERIC_CSV,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    fileFormats.forEach { fmt ->
                        FilterChip(
                            selected = uiState.formatOverride == fmt,
                            onClick = { onFormatOverrideChanged(fmt) },
                            label = { Text(formatDisplayName(fmt)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }
            }
        }

        if (uiState.isAnalyzing) {
            item {
                AnalyzingProgressCard(progress = uiState.progress, onCancel = onCancelAnalyze)
            }
        }
    }
}

@Composable
private fun AnalyzingProgressCard(
    progress: ImportProgress?,
    onCancel: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stageDisplayText(progress?.stage ?: ImportStage.PARSING),
                style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            TextButton(
                onClick = onCancel,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.import_cancel_button))
            }
        }
    }
}

@Composable
private fun MapColumnsStep(
    uiState: ImportUiState,
    onUpdateMapping: (Int, GenericFieldTarget) -> Unit,
    onContinue: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text(
                text = stringResource(R.string.import_map_heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.import_map_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        items(uiState.csvHeaders.indices.toList(), key = { it }) { colIdx ->
            val header = uiState.csvHeaders[colIdx].ifBlank { "Column ${colIdx + 1}" }
            val currentTarget = uiState.csvMapping.columnToTarget[colIdx] ?: GenericFieldTarget.IGNORE
            ColumnMappingRow(
                headerName = header,
                currentTarget = currentTarget,
                onSelectTarget = { target -> onUpdateMapping(colIdx, target) },
                columnIndex = colIdx,
            )
        }

        if (uiState.maskedSampleRows.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.import_map_sample_heading),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(6.dp))
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uiState.maskedSampleRows.forEach { row ->
                            Text(
                                text = row.joinToString("  |  "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onContinue,
                enabled = !uiState.isAnalyzing,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("import_map_continue_btn"),
            ) {
                Text(stringResource(R.string.import_map_continue))
            }
        }
    }
}

@Composable
private fun ColumnMappingRow(
    headerName: String,
    currentTarget: GenericFieldTarget,
    onSelectTarget: (GenericFieldTarget) -> Unit,
    columnIndex: Int,
) {
    var expanded by remember { mutableStateOf(false) }
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = headerName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box {
                OutlinedButton(
                    onClick = { expanded = true },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("import_col_map_btn_$columnIndex"),
                ) {
                    Text(targetDisplayName(currentTarget))
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    GenericFieldTarget.entries.forEach { target ->
                        DropdownMenuItem(
                            text = { Text(targetDisplayName(target)) },
                            onClick = {
                                expanded = false
                                onSelectTarget(target)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewStep(
    uiState: ImportUiState,
    onUpdateOptions: ((ImportOptions) -> ImportOptions) -> Unit,
    onSwitchFormat: () -> Unit,
    onStartImport: () -> Unit,
) {
    val preview = uiState.preview ?: return
    val isKeePass = preview.format == ImportFormat.KEEPASS_XML ||
        preview.format == ImportFormat.KEEPASSXC_CSV
    val isMigration = preview.format == ImportFormat.GOOGLE_MIGRATION

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            PreviewSummaryCard(preview = preview, onSwitchFormat = onSwitchFormat)
        }

        if (preview.missingBatchNotices.isNotEmpty()) {
            item {
                WarningListCard(
                    title = stringResource(R.string.import_preview_missing_batches_title),
                    lines = preview.missingBatchNotices,
                )
            }
        }

        if (preview.warningCounts.isNotEmpty()) {
            item {
                val lines = preview.warningCounts.map { (reason, count) -> warningText(reason, count) }
                WarningListCard(
                    title = stringResource(R.string.import_preview_warnings_title),
                    lines = lines,
                )
            }
        }

        item {
            PreviewOptionsCard(
                preview = preview,
                options = uiState.options,
                isKeePass = isKeePass,
                isMigration = isMigration,
                onUpdateOptions = onUpdateOptions,
            )
        }

        if (preview.sampleEntries.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.import_preview_sample_titles, preview.sampleEntries.size),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
            }
            items(preview.sampleEntries.indices.toList(), key = { it }) { idx ->
                val item = preview.sampleEntries[idx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.type.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Button(
                onClick = onStartImport,
                enabled = preview.totalImportableCount > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("import_preview_start_btn"),
            ) {
                Text(stringResource(R.string.import_action_start, preview.totalImportableCount))
            }
        }
    }
}

@Composable
private fun PreviewSummaryCard(
    preview: ImportPreview,
    onSwitchFormat: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.import_preview_heading),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = formatDisplayName(preview.format),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = stringResource(R.string.import_preview_total_importable, preview.totalImportableCount),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(R.string.import_preview_total_parsed, preview.totalParsed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.import_preview_duplicates_count, preview.duplicateCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            preview.countsByType.forEach { (type, count) ->
                if (count > 0) {
                    Text(
                        text = entryTypeCountText(type, count),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (preview.format != ImportFormat.GOOGLE_MIGRATION) {
                TextButton(
                    onClick = onSwitchFormat,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.import_preview_wrong_format))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewOptionsCard(
    preview: ImportPreview,
    options: ImportOptions,
    isKeePass: Boolean,
    isMigration: Boolean,
    onUpdateOptions: ((ImportOptions) -> ImportOptions) -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.import_preview_duplicates_policy_title),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = options.duplicatesPolicy == DuplicatesPolicy.SKIP,
                    onClick = {
                        onUpdateOptions { it.copy(duplicatesPolicy = DuplicatesPolicy.SKIP) }
                    },
                    label = { Text(stringResource(R.string.import_policy_skip)) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
                FilterChip(
                    selected = options.duplicatesPolicy == DuplicatesPolicy.IMPORT_ALL,
                    onClick = {
                        onUpdateOptions { it.copy(duplicatesPolicy = DuplicatesPolicy.IMPORT_ALL) }
                    },
                    label = { Text(stringResource(R.string.import_policy_import_all)) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
            }

            if (!isMigration) {
                OptionSwitchRow(
                    label = stringResource(R.string.import_option_create_folders),
                    checked = options.createFolders,
                    onCheckedChange = { checked -> onUpdateOptions { it.copy(createFolders = checked) } },
                )
                if (options.createFolders &&
                    (preview.foldersToCreate.isNotEmpty() || preview.existingFolderReusedCount > 0)
                ) {
                    Text(
                        text = stringResource(
                            R.string.import_preview_folders_summary,
                            preview.foldersToCreate.size,
                            preview.existingFolderReusedCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (preview.folderCapOverflowCount > 0) {
                    Text(
                        text = stringResource(
                            R.string.import_preview_folder_cap_warning,
                            preview.folderCapOverflowCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OptionSwitchRow(
                    label = stringResource(R.string.import_option_import_favorites),
                    checked = options.importFavorites,
                    onCheckedChange = { checked -> onUpdateOptions { it.copy(importFavorites = checked) } },
                )
            }

            if (isKeePass) {
                OptionSwitchRow(
                    label = stringResource(R.string.import_option_include_recycle_bin),
                    checked = options.includeRecycleBin,
                    onCheckedChange = { checked -> onUpdateOptions { it.copy(includeRecycleBin = checked) } },
                )
            }

            if (isMigration || preview.totpCount > 0) {
                OptionSwitchRow(
                    label = stringResource(R.string.import_option_import_totp),
                    checked = options.importTotp,
                    onCheckedChange = { checked -> onUpdateOptions { it.copy(importTotp = checked) } },
                )
            }

            if (isMigration && options.importTotp) {
                Text(
                    text = stringResource(
                        R.string.import_preview_totp_summary,
                        preview.totpAttachCount,
                        preview.totpCreateNewCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OptionSwitchRow(
                    label = stringResource(R.string.import_option_always_create_totp),
                    checked = options.alwaysCreateTotpEntries,
                    onCheckedChange = { checked ->
                        onUpdateOptions { it.copy(alwaysCreateTotpEntries = checked) }
                    },
                )
            }
        }
    }
}

@Composable
private fun OptionSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun WarningListCard(
    title: String,
    lines: List<String>,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            lines.forEach { line ->
                Text(
                    text = "• $line",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun ImportingStep(
    uiState: ImportUiState,
    onRequestCancel: () -> Unit,
) {
    val progress = uiState.progress
    val fraction = if (progress != null && progress.total > 0) {
        (progress.current.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stageDisplayText(progress?.stage ?: ImportStage.WRITING),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(16.dp))
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.import_progress_counter,
                    progress?.current ?: 0,
                    progress?.total ?: 0,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(24.dp))
        OutlinedButton(
            onClick = onRequestCancel,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("import_cancel_btn"),
        ) {
            Text(stringResource(R.string.import_cancel_button))
        }
    }
}

@Composable
private fun ResultStep(
    uiState: ImportUiState,
    onPromptDeleteFile: () -> Unit,
    onDone: () -> Unit,
) {
    val summary = uiState.resultSummary ?: return
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("import_result_card")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.import_result_heading),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(R.string.import_result_total, summary.totalImported),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    summary.importedByType.forEach { (type, count) ->
                        if (count > 0) {
                            Text(
                                text = entryTypeCountText(type, count),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (summary.totpAttached > 0 || summary.totpCreated > 0) {
                        Text(
                            text = stringResource(
                                R.string.import_result_totp_summary,
                                summary.totpAttached,
                                summary.totpCreated,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (summary.skippedDuplicates > 0) {
                        Text(
                            text = stringResource(
                                R.string.import_result_duplicates_skipped,
                                summary.skippedDuplicates,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (summary.foldersCreated > 0) {
                        Text(
                            text = stringResource(
                                R.string.import_result_folders_created,
                                summary.foldersCreated,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (summary.foldersOverflowCount > 0) {
                        Text(
                            text = stringResource(
                                R.string.import_preview_folder_cap_warning,
                                summary.foldersOverflowCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (summary.missingBatchNotices.isNotEmpty()) {
            item {
                WarningListCard(
                    title = stringResource(R.string.import_preview_missing_batches_title),
                    lines = summary.missingBatchNotices,
                )
            }
        }

        if (summary.warningCounts.isNotEmpty()) {
            item {
                WarningListCard(
                    title = stringResource(R.string.import_preview_warnings_title),
                    lines = summary.warningCounts.map { (reason, count) -> warningText(reason, count) },
                )
            }
        }

        if (uiState.hasSelectedDocument) {
            item {
                DeleteOriginalFileCard(
                    canDelete = uiState.canDeleteOriginalFile,
                    status = uiState.deleteFileStatus,
                    onPromptDelete = onPromptDeleteFile,
                )
            }
        }

        item {
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("import_done_btn"),
            ) {
                Text(stringResource(R.string.import_result_done))
            }
        }
    }
}

@Composable
private fun DeleteOriginalFileCard(
    canDelete: Boolean,
    status: DeleteFileStatus,
    onPromptDelete: () -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.import_result_delete_card_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(R.string.import_result_delete_card_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (status) {
                DeleteFileStatus.DELETED -> Text(
                    text = stringResource(R.string.import_result_deleted_ok),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                DeleteFileStatus.UNSUPPORTED_OR_FAILED -> Text(
                    text = stringResource(R.string.import_result_delete_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                DeleteFileStatus.NONE -> {
                    if (canDelete) {
                        OutlinedButton(
                            onClick = onPromptDelete,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("import_delete_file_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.import_result_delete_action))
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.import_result_delete_unsupported),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun formatDisplayName(format: ImportFormat?): String = stringResource(
    when (format) {
        null -> R.string.import_format_auto
        ImportFormat.BITWARDEN_JSON -> R.string.import_format_bitwarden_json
        ImportFormat.BITWARDEN_CSV -> R.string.import_format_bitwarden_csv
        ImportFormat.CHROME_CSV -> R.string.import_format_chrome_csv
        ImportFormat.FIREFOX_CSV -> R.string.import_format_firefox_csv
        ImportFormat.KEEPASS_XML -> R.string.import_format_keepass_xml
        ImportFormat.KEEPASSXC_CSV -> R.string.import_format_keepassxc_csv
        ImportFormat.GOOGLE_MIGRATION -> R.string.import_format_google_migration
        ImportFormat.GENERIC_CSV -> R.string.import_format_generic_csv
    },
)

@Composable
private fun targetDisplayName(target: GenericFieldTarget): String = stringResource(
    when (target) {
        GenericFieldTarget.IGNORE -> R.string.import_target_ignore
        GenericFieldTarget.TITLE -> R.string.import_target_title
        GenericFieldTarget.USERNAME -> R.string.import_target_username
        GenericFieldTarget.PASSWORD -> R.string.import_target_password
        GenericFieldTarget.URL -> R.string.import_target_url
        GenericFieldTarget.NOTES -> R.string.import_target_notes
        GenericFieldTarget.TOTP -> R.string.import_target_totp
        GenericFieldTarget.FOLDER -> R.string.import_target_folder
        GenericFieldTarget.TYPE -> R.string.import_target_type
    },
)

@Composable
private fun stageDisplayText(stage: ImportStage): String = stringResource(
    when (stage) {
        ImportStage.PARSING -> R.string.import_stage_parsing
        ImportStage.CHECKING_DUPLICATES -> R.string.import_stage_deduping
        ImportStage.WRITING -> R.string.import_stage_writing
    },
)

@Composable
private fun entryTypeCountText(type: VaultEntryType, count: Int): String = stringResource(
    when (type) {
        VaultEntryType.LOGIN -> R.string.import_type_logins
        VaultEntryType.SECURE_NOTE -> R.string.import_type_notes
        VaultEntryType.CARD -> R.string.import_type_cards
        VaultEntryType.IDENTITY -> R.string.import_type_identities
        VaultEntryType.WIFI -> R.string.import_type_wifi
    },
    count,
)

@Composable
private fun warningText(reason: ImportWarningReason, count: Int): String = when (reason) {
    ImportWarningReason.TRUNCATED_FIELD -> stringResource(R.string.import_warn_truncated, count)
    ImportWarningReason.HOTP_SKIPPED -> stringResource(R.string.import_warn_hotp, count)
    ImportWarningReason.STEAM_TOTP_SKIPPED -> stringResource(R.string.import_warn_steam, count)
    ImportWarningReason.MD5_TOTP_SKIPPED -> stringResource(R.string.import_warn_md5, count)
    ImportWarningReason.UNSUPPORTED_TOTP_SKIPPED -> stringResource(R.string.import_warn_unsupported_totp, count)
    ImportWarningReason.NO_PASSWORD_LOGIN -> stringResource(R.string.import_warn_no_password, count)
    ImportWarningReason.RAGGED_CSV_ROW -> stringResource(R.string.import_warn_ragged_csv, count)
    ImportWarningReason.MISSING_MIGRATION_BATCH -> stringResource(R.string.import_warn_missing_batch)
    ImportWarningReason.RECYCLE_BIN_SKIPPED -> stringResource(R.string.import_warn_recycle_bin, count)
}

private data class SourceOption(
    val source: ImportSource,
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
    val tag: String,
)

