package com.clipvault.app.features.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.ClipVaultTopBar

/**
 * Production Folders and Category Management screen.
 * Supports scope switching (Clips, Templates, Vault), reordering with drag/accessibility actions,
 * starter folders, real-time contrast-compliant color badges, and safe non-destructive folder deletions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(
    onBackClick: () -> Unit,
    onNavigateToUnlock: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: FoldersViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FolderUiEvent.ShowSnackbar -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ClipVaultTopBar(
                title = stringResource(R.string.title_folders),
                onBackClick = onBackClick,
            )
        },
        floatingActionButton = {
            if (!(uiState.selectedScope == FolderScope.VAULT && uiState.isVaultLocked)) {
                FloatingActionButton(
                    onClick = { viewModel.openCreateEditor() },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.folders_new_folder),
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Scope Tab Row
            PrimaryTabRow(
                selectedTabIndex = uiState.selectedScope.ordinal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                FolderScope.entries.forEach { scope ->
                    Tab(
                        selected = uiState.selectedScope == scope,
                        onClick = { viewModel.selectScope(scope) },
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (scope == FolderScope.VAULT && uiState.isVaultLocked) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Text(
                                    text = when (scope) {
                                        FolderScope.CLIPS -> stringResource(R.string.folders_scope_clips)
                                        FolderScope.TEMPLATES -> stringResource(R.string.folders_scope_templates)
                                        FolderScope.VAULT -> stringResource(R.string.folders_scope_vault)
                                    },
                                )
                            }
                        },
                    )
                }
            }

            // Body
            if (uiState.selectedScope == FolderScope.VAULT && uiState.isVaultLocked) {
                VaultLockedState(
                    onUnlockClick = onNavigateToUnlock,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                FolderListContent(
                    uiState = uiState,
                    onMoveUp = viewModel::moveUp,
                    onMoveDown = viewModel::moveDown,
                    onEdit = viewModel::openEditEditor,
                    onDelete = viewModel::requestDelete,
                    onAddSuggested = viewModel::addSuggestedFolders,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    // Editor Bottom Sheet
    if (uiState.isEditorOpen) {
        FolderEditorSheet(
            folder = uiState.editingFolder,
            onDismiss = viewModel::dismissEditor,
            onSave = viewModel::saveFolder,
        )
    }

    // Delete Confirmation Dialog
    uiState.deleteCandidate?.let { candidate ->
        FolderDeleteConfirmDialog(
            candidate = candidate,
            scope = uiState.selectedScope,
            onConfirm = viewModel::confirmDelete,
            onDismiss = viewModel::dismissDelete,
        )
    }
}

@Composable
private fun FolderListContent(
    uiState: FoldersUiState,
    onMoveUp: (Long) -> Unit,
    onMoveDown: (Long) -> Unit,
    onEdit: (Folder) -> Unit,
    onDelete: (FolderWithCount) -> Unit,
    onAddSuggested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // "No Folder" Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.folders_no_folder),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.folders_item_count,
                                uiState.noFolderCount,
                                uiState.noFolderCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Folders list or empty state
        if (uiState.folders.isEmpty()) {
            item {
                EmptyFoldersState(
                    onAddSuggested = onAddSuggested,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 40.dp),
                )
            }
        } else {
            itemsIndexed(
                items = uiState.folders,
                key = { _, item -> item.folder.id },
            ) { index, item ->
                val folder = item.folder
                val style = resolveFolderStyle(folder.colorHex)
                val moveUpActionLabel = stringResource(R.string.folders_move_up)
                val moveDownActionLabel = stringResource(R.string.folders_move_down)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            customActions = listOfNotNull(
                                if (index > 0) {
                                    CustomAccessibilityAction(moveUpActionLabel) {
                                        onMoveUp(folder.id)
                                        true
                                    }
                                } else null,
                                if (index < uiState.folders.lastIndex) {
                                    CustomAccessibilityAction(moveDownActionLabel) {
                                        onMoveDown(folder.id)
                                        true
                                    }
                                } else null,
                            )
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(style.accentColor.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = FolderIcons.resolveIcon(folder.iconKey),
                                contentDescription = null,
                                tint = style.accentColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = pluralStringResource(
                                    R.plurals.folders_item_count,
                                    item.count,
                                    item.count,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // Reorder buttons
                        IconButton(
                            onClick = { onMoveUp(folder.id) },
                            enabled = index > 0,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = moveUpActionLabel,
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        IconButton(
                            onClick = { onMoveDown(folder.id) },
                            enabled = index < uiState.folders.lastIndex,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = moveDownActionLabel,
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        // Edit button
                        IconButton(
                            onClick = { onEdit(folder) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.folders_edit_folder),
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        // Delete button
                        IconButton(
                            onClick = { onDelete(item) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.folders_delete_folder),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFoldersState(
    onAddSuggested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Default.FolderOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = stringResource(R.string.folders_empty_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.folders_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedButton(onClick = onAddSuggested) {
            Text(stringResource(R.string.folders_add_starter))
        }
    }
}

@Composable
private fun VaultLockedState(
    onUnlockClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.folders_vault_locked_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.folders_vault_locked_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        OutlinedButton(onClick = onUnlockClick) {
            Text(stringResource(R.string.folders_unlock_button))
        }
    }
}

@Composable
private fun FolderDeleteConfirmDialog(
    candidate: FolderDeleteCandidate,
    scope: FolderScope,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val folder = candidate.folderWithCount.folder

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.folders_delete_dialog_title, folder.name))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (scope == FolderScope.CLIPS) {
                        stringResource(R.string.folders_delete_dialog_message_clips)
                    } else {
                        stringResource(R.string.folders_delete_dialog_message_general)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (scope == FolderScope.CLIPS && candidate.unprotectedClipsCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(
                                R.string.folders_delete_dialog_warning_unprotected,
                                candidate.unprotectedClipsCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (scope == FolderScope.CLIPS && candidate.referencingRulesCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.folders_delete_dialog_warning_rules,
                                candidate.referencingRulesCount,
                                candidate.referencingRulesCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.folders_delete_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
