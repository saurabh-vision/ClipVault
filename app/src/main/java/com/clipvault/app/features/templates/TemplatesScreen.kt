package com.clipvault.app.features.templates

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import com.clipvault.app.features.clips.FolderFilterChipRow
import com.clipvault.app.features.folders.MoveToFolderSheet
import com.clipvault.app.ui.components.AppSearchField
import com.clipvault.app.ui.components.EmptyState
import com.clipvault.app.ui.components.InfoBanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.ClipVaultTopBar
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesScreen(
    modifier: Modifier = Modifier,
    viewModel: TemplatesViewModel = hiltViewModel(),
    onBackClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var overflowMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var exportPayloadPending by remember { mutableStateOf<String?>(null) }
    var movingTemplateId by remember { mutableStateOf<Long?>(null) }

    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val payload = exportPayloadPending
        if (uri != null && payload != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
            }
        }
        exportPayloadPending = null
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val jsonString = input.reader(Charsets.UTF_8).readText()
                viewModel.onImportJsonPicked(jsonString)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is TemplateUiEvent.ShowSnackbar -> {
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = event.actionLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed && event.actionLabel == "Undo") {
                        viewModel.onUndoDelete()
                    }
                }
                is TemplateUiEvent.CopyToClipboard -> { /* Handled in VM */ }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ClipVaultTopBar(
                title = stringResource(R.string.title_templates),
                onBackClick = onBackClick,
                actions = {
                    IconButton(onClick = { overflowMenuExpanded = true }) {
                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(
                        expanded = overflowMenuExpanded,
                        onDismissRequest = { overflowMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.templates_menu_load_examples)) },
                            onClick = {
                                overflowMenuExpanded = false
                                viewModel.onInsertExamples()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.templates_menu_export_json)) },
                            onClick = {
                                overflowMenuExpanded = false
                                viewModel.onExportTemplates { json ->
                                    exportPayloadPending = json
                                    createDocLauncher.launch("clipvault_templates.json")
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.templates_menu_import_json)) },
                            onClick = {
                                overflowMenuExpanded = false
                                openDocLauncher.launch(arrayOf("application/json", "text/*"))
                            },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { viewModel.onOpenEditor(null) }) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Add Template")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            // Search Bar
            AppSearchField(
                query = uiState.searchQuery,
                onQueryChange = viewModel::onSearchQueryChanged,
                placeholder = stringResource(R.string.templates_search_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )

            // One-time beginner hint
            if (!uiState.isHintDismissed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    InfoBanner(
                        message = stringResource(R.string.templates_one_time_hint),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = viewModel::onDismissHint) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_dismiss),
                        )
                    }
                }
            }

            // Folder Filter Chips
            if (uiState.folders.isNotEmpty()) {
                FolderFilterChipRow(
                    folders = uiState.folders,
                    selectedFolderId = uiState.selectedFolderId,
                    onSelectFolderId = viewModel::onSelectFolderId,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            // Filter & Sort Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = !uiState.favoritesOnly,
                    onClick = { if (uiState.favoritesOnly) viewModel.onToggleFavoritesOnly() },
                    label = { Text(stringResource(R.string.templates_filter_all, uiState.totalCount)) },
                )
                FilterChip(
                    selected = uiState.favoritesOnly,
                    onClick = { if (!uiState.favoritesOnly) viewModel.onToggleFavoritesOnly() },
                    label = { Text(stringResource(R.string.filter_favorites)) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (uiState.favoritesOnly) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
                Box {
                    val sortLabelRes = when (uiState.sortOrder) {
                        TemplateSortOrder.RECENT -> R.string.templates_sort_recent
                        TemplateSortOrder.MOST_USED -> R.string.templates_sort_most_used
                        TemplateSortOrder.TITLE_AZ -> R.string.templates_sort_az
                    }
                    FilterChip(
                        selected = uiState.sortOrder != TemplateSortOrder.RECENT,
                        onClick = { sortMenuExpanded = true },
                        label = { Text(stringResource(sortLabelRes)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.templates_sort_cd),
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.templates_sort_recent)) },
                            onClick = {
                                sortMenuExpanded = false
                                viewModel.onSortOrderChanged(TemplateSortOrder.RECENT)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.templates_sort_most_used)) },
                            onClick = {
                                sortMenuExpanded = false
                                viewModel.onSortOrderChanged(TemplateSortOrder.MOST_USED)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.templates_sort_az)) },
                            onClick = {
                                sortMenuExpanded = false
                                viewModel.onSortOrderChanged(TemplateSortOrder.TITLE_AZ)
                            },
                        )
                    }
                }
            }

            // Template List / Empty State
            if (uiState.templates.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    if (uiState.searchQuery.isNotBlank()) {
                        EmptyState(
                            icon = Icons.Default.SearchOff,
                            message = stringResource(R.string.empty_search_query_title, uiState.searchQuery.trim()),
                            actionLabel = stringResource(R.string.action_clear_search),
                            onActionClick = { viewModel.onSearchQueryChanged("") },
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EmptyState(
                                icon = Icons.Default.Description,
                                message = stringResource(R.string.templates_empty_message),
                                actionLabel = stringResource(R.string.templates_add_sample_action),
                                onActionClick = viewModel::onInsertExamples,
                            )
                            TextButton(onClick = { viewModel.onOpenEditor(null) }) {
                                Text(stringResource(R.string.templates_create_action))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = uiState.templates,
                        key = { it.id },
                    ) { template ->
                        TemplateRow(
                            template = template,
                            onUseClick = { viewModel.onOpenUseSheet(template) },
                            onEditClick = { viewModel.onOpenEditor(template) },
                            onDuplicateClick = { viewModel.onDuplicateTemplate(template) },
                            onDeleteClick = { viewModel.onDeleteTemplate(template) },
                            onFavoriteToggle = { viewModel.onToggleFavorite(template) },
                            onMoveToFolder = { movingTemplateId = template.id },
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(80.dp))
                    }
                }
            }
        }
    }

    // Modal Editor Sheet
    if (uiState.isEditorOpen) {
        TemplateEditorSheet(
            template = uiState.editingTemplate,
            folders = uiState.folders,
            onDismiss = viewModel::onCloseEditor,
            onSave = { title, body, isFavorite, folderId ->
                viewModel.onSaveTemplate(title, body, isFavorite, folderId)
            },
        )
    }

    // Use Template Sheet
    val activeForUse = uiState.activeTemplateForUse
    if (activeForUse != null) {
        UseTemplateSheet(
            template = activeForUse,
            savedValues = uiState.activeSavedValues,
            latestClipText = uiState.latestClipText,
            onDismiss = viewModel::onCloseUseSheet,
            onSaveValues = { values -> viewModel.onSaveTemplateValues(activeForUse.id, values) },
            onCopy = { text -> viewModel.onCopyRendered(text, activeForUse.id) },
            onSaveAsClip = { text -> viewModel.onSaveAsClip(text, activeForUse.id) },
        )
    }

    // Import Preview Dialog
    val preview = uiState.importPreview
    if (preview != null) {
        AlertDialog(
            onDismissRequest = viewModel::onDismissImportPreview,
            title = { Text(stringResource(R.string.templates_import_dialog_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.templates_import_total_in_file, preview.totalInFile))
                    Text(stringResource(R.string.templates_import_new_count, preview.totalInFile - preview.duplicatesCount))
                    if (preview.duplicatesCount > 0) {
                        Text(
                            text = stringResource(R.string.templates_import_conflicts_count, preview.duplicatesCount),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.templates_import_conflict_prompt),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.onConfirmImport(TemplateTransfer.ConflictResolution.RENAME)
                    },
                ) {
                    Text(stringResource(R.string.templates_import_action_rename))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            viewModel.onConfirmImport(TemplateTransfer.ConflictResolution.OVERWRITE)
                        },
                    ) {
                        Text(stringResource(R.string.templates_import_action_overwrite))
                    }
                    TextButton(
                        onClick = {
                            viewModel.onConfirmImport(TemplateTransfer.ConflictResolution.SKIP)
                        },
                    ) {
                        Text(stringResource(R.string.templates_import_action_skip))
                    }
                }
            },
        )
    }

    if (movingTemplateId != null) {
        val t = uiState.templates.firstOrNull { it.id == movingTemplateId }
        MoveToFolderSheet(
            currentFolderId = t?.folderId,
            folders = uiState.folders,
            onSelectFolder = { targetFolderId ->
                movingTemplateId?.let { viewModel.moveTemplateToFolder(it, targetFolderId) }
                movingTemplateId = null
            },
            onCreateFolderClick = { movingTemplateId = null },
            onDismiss = { movingTemplateId = null },
        )
    }
}
