package com.clipvault.app.features.clips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.TrashRetention

/**
 * Bottom sheet allowing users to manually create a new clipboard history clip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddClipBottomSheet(
    sheetState: SheetState,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var contentText by rememberSaveable { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                text = stringResource(R.string.add_clip_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = contentText,
                onValueChange = { contentText = it },
                placeholder = { Text(stringResource(R.string.add_clip_hint)) },
                minLines = 4,
                maxLines = 8,
                supportingText = {
                    Text(
                        text = "${contentText.length} characters",
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }

                Button(
                    onClick = {
                        val trimmed = contentText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSave(trimmed)
                            onDismiss()
                        }
                    },
                    enabled = contentText.isNotBlank(),
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

private data class EmptyStateConfig(
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int,
    val showAddAction: Boolean = false,
    val showClearSearchAction: Boolean = false,
)

/**
 * Empty state visual container with contextual messaging per filter type or search state.
 */
@Composable
fun EmptyStateView(
    filter: ClipFilter,
    onAddClipClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSearching: Boolean = false,
    searchQuery: String = "",
    onClearSearchClick: () -> Unit = {},
    showSetupShortcut: Boolean = false,
    onTryItClick: () -> Unit = {},
) {
    val config = when {
        isSearching -> {
            EmptyStateConfig(
                icon = Icons.Default.SearchOff,
                titleRes = R.string.empty_search_title,
                descRes = R.string.empty_search_desc,
                showClearSearchAction = true,
            )
        }
        filter == ClipFilter.ALL -> {
            EmptyStateConfig(
                icon = Icons.Default.ContentPaste,
                titleRes = R.string.empty_history_title,
                descRes = R.string.empty_history_desc,
                showAddAction = true,
            )
        }
        filter == ClipFilter.FAVORITES -> {
            EmptyStateConfig(
                icon = Icons.Default.FavoriteBorder,
                titleRes = R.string.empty_favorites_title,
                descRes = R.string.empty_favorites_desc,
            )
        }
        filter == ClipFilter.TRASH -> {
            EmptyStateConfig(
                icon = Icons.Default.DeleteOutline,
                titleRes = R.string.empty_trash_title,
                descRes = R.string.empty_trash_desc,
            )
        }
        else -> {
            EmptyStateConfig(
                icon = Icons.Default.FilterList,
                titleRes = R.string.empty_filter_title,
                descRes = R.string.empty_filter_desc,
            )
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = config.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val titleText = if (isSearching && searchQuery.isNotBlank()) {
            stringResource(R.string.empty_search_query_title, searchQuery.trim())
        } else {
            stringResource(config.titleRes)
        }

        Text(
            text = titleText,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(config.descRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        if (config.showAddAction) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onAddClipClick) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(text = stringResource(R.string.action_add_clip))
            }
            if (showSetupShortcut) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onTryItClick) {
                    Text(text = stringResource(R.string.action_try_it_setup))
                }
            }
        }

        if (config.showClearSearchAction) {
            Spacer(modifier = Modifier.height(20.dp))
            OutlinedButton(onClick = onClearSearchClick) {
                Icon(
                    imageVector = Icons.Default.Clear,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(text = stringResource(R.string.action_clear_search))
            }
        }
    }
}

/**
 * Reusable confirmation dialog for destructive actions.
 */
@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(text = message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Information banner displayed at the top of the Trash screen.
 */
@Composable
fun TrashInfoBanner(
    hasTrashItems: Boolean,
    onEmptyTrashClick: () -> Unit,
    modifier: Modifier = Modifier,
    trashRetention: TrashRetention = TrashRetention.DEFAULT,
) {
    Card(
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )

            Spacer(modifier = Modifier.width(8.dp))

            val bannerText = if (trashRetention == TrashRetention.NEVER || trashRetention.days == null) {
                stringResource(R.string.trash_banner_never)
            } else {
                stringResource(R.string.trash_retention_banner, trashRetention.days)
            }

            Text(
                text = bannerText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )

            if (hasTrashItems) {
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = onEmptyTrashClick) {
                    Text(
                        text = stringResource(R.string.action_empty_trash),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

