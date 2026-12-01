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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import com.clipvault.app.features.clips.FolderFilterChipRow
import com.clipvault.app.features.folders.MoveToFolderSheet
import com.clipvault.app.features.folders.FolderIcons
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
import com.clipvault.app.R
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
                            text = { Text("Load Example Templates") },
                            onClick = {
                                overflowMenuExpanded = false
                                viewModel.onInsertExamples()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Export Templates (JSON)") },
                            onClick = {
                                overflowMenuExpanded = false
                                viewModel.onExportTemplates { json ->
                                    exportPayloadPending = json
                                    createDocLauncher.launch("clipvault_templates.json")
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Import Templates (JSON)") },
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
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::onSearchQueryChanged,
                placeholder = { Text("Search templates...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )

            // Folder Filter Chips
            if (uiState.folders.isNotEmpty()) {
                FolderFilterChipRow(
                    folders = uiState.folders,
                    selectedFolderId = uiState.selectedFolderId,
                    onSelectFolderId = viewModel::onSelectFolderId,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            // Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !uiState.favoritesOnly,
                    onClick = { if (uiState.favoritesOnly) viewModel.onToggleFavoritesOnly() },
                    label = { Text("All (${uiState.totalCount})") },
                )
                FilterChip(
                    selected = uiState.favoritesOnly,
                    onClick = { if (!uiState.favoritesOnly) viewModel.onToggleFavoritesOnly() },
                    label = { Text("Favorites") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (uiState.favoritesOnly) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            // Template List / Empty State
            if (uiState.templates.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (uiState.searchQuery.isNotBlank()) {
                                "No templates match your search"
                            } else {
                                "No templates yet"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Create templates with variables like {Name}, {Date}, " +
                                "or {Clipboard} for quick pasting.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        if (uiState.searchQuery.isBlank()) {
                            Spacer(modifier = Modifier.height(24.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(onClick = { viewModel.onOpenEditor(null) }) {
                                    Text("Create Template")
                                }
                                OutlinedButton(onClick = viewModel::onInsertExamples) {
                                    Text("Load Examples")
                                }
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
                        TemplateCard(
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
            onDismiss = viewModel::onCloseEditor,
            onSave = viewModel::onSaveTemplate,
        )
    }

    // Use Template Sheet
    val activeForUse = uiState.activeTemplateForUse
    if (activeForUse != null) {
        UseTemplateSheet(
            template = activeForUse,
            onDismiss = viewModel::onCloseUseSheet,
            onCopy = { text -> viewModel.onCopyRendered(text, activeForUse.id) },
        )
    }

    // Import Preview Dialog
    val preview = uiState.importPreview
    if (preview != null) {
        AlertDialog(
            onDismissRequest = viewModel::onDismissImportPreview,
            title = { Text("Import Templates") },
            text = {
                Column {
                    Text("Total templates in file: ${preview.totalInFile}")
                    Text("New templates: ${preview.totalInFile - preview.duplicatesCount}")
                    if (preview.duplicatesCount > 0) {
                        Text(
                            text = "Conflicting titles: ${preview.duplicatesCount}",
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "How would you like to handle conflicts?",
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
                    Text("Rename")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            viewModel.onConfirmImport(TemplateTransfer.ConflictResolution.OVERWRITE)
                        },
                    ) {
                        Text("Overwrite")
                    }
                    TextButton(
                        onClick = {
                            viewModel.onConfirmImport(TemplateTransfer.ConflictResolution.SKIP)
                        },
                    ) {
                        Text("Skip")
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

@Composable
private fun TemplateCard(
    template: Template,
    onUseClick: () -> Unit,
    onEditClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onMoveToFolder: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val parsed = remember(template.body) { TemplateEngine.parse(template.body) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onUseClick),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = template.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onFavoriteToggle) {
                    Icon(
                        imageVector = if (template.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Favorite",
                        tint = if (template.isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = template.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Variable pills
            if (parsed.variables.isNotEmpty() || parsed.builtIns.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (v in parsed.variables) {
                        SuggestionChip(
                            onClick = onUseClick,
                            label = { Text("{${v.name}}", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                    for (b in parsed.builtIns) {
                        SuggestionChip(
                            onClick = onUseClick,
                            label = { Text("{${b.name}}", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (template.useCount > 0) "Used ${template.useCount} times" else "Not used yet",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row {
                    IconButton(onClick = onMoveToFolder) {
                        Icon(Icons.Default.DriveFileMove, contentDescription = "Move to folder")
                    }
                    IconButton(onClick = onEditClick) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit")
                    }
                    IconButton(onClick = onDuplicateClick) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate")
                    }
                    IconButton(onClick = onDeleteClick) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Button(onClick = onUseClick) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Use")
                    }
                }
            }
        }
    }
}
