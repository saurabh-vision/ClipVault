package com.clipvault.app.features.clips

import android.content.Context
import android.content.Intent
import com.clipvault.app.core.util.launchSafely
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.folders.FolderIcons
import com.clipvault.app.features.folders.FolderWithCount
import com.clipvault.app.features.folders.resolveFolderStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClipboardTopAppBar(
    uiState: ClipboardUiState,
    onStartSearch: () -> Unit,
    onEmptyTrash: () -> Unit,
) {
    val isTrashView = uiState.filter == ClipFilter.TRASH

    TopAppBar(
        title = {
            Column {
                Text(
                    text = if (isTrashView) {
                        stringResource(R.string.filter_trash)
                    } else {
                        stringResource(R.string.title_clips)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (uiState.counts.activeCount > 0 && !isTrashView) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.clips_count,
                            uiState.counts.activeCount,
                            uiState.counts.activeCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        actions = {
            IconButton(onClick = onStartSearch) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.cd_search),
                )
            }
            if (isTrashView && uiState.counts.trashCount > 0) {
                IconButton(onClick = onEmptyTrash) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = stringResource(R.string.action_empty_trash),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList")
internal fun ClipboardSelectionTopAppBar(
    selectedCount: Int,
    isTrashView: Boolean,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onTrashSelected: () -> Unit,
    onRestoreSelected: () -> Unit,
    onDeleteSelectedPermanently: () -> Unit,
    onMoveToFolder: (() -> Unit)? = null,
    onSetExpirySelected: (() -> Unit)? = null,
    onMergeSelected: (() -> Unit)? = null,
    onCopyAllSelected: (() -> Unit)? = null,
    onShareSelected: (() -> Unit)? = null,
) {
    var showSelectionMenu by remember { mutableStateOf(false) }

    TopAppBar(
        title = {
            Text(
                text = pluralStringResource(
                    R.plurals.selected_count,
                    selectedCount,
                    selectedCount,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        navigationIcon = {
            IconButton(onClick = onClearSelection) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_clear_selection),
                )
            }
        },
        actions = {
            if (isTrashView) {
                IconButton(onClick = onSelectAll) {
                    Icon(
                        imageVector = Icons.Default.SelectAll,
                        contentDescription = stringResource(R.string.action_select_all),
                    )
                }
                IconButton(onClick = onRestoreSelected) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = stringResource(R.string.action_restore),
                    )
                }
                IconButton(onClick = onDeleteSelectedPermanently) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = stringResource(R.string.action_delete_forever),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                if (onMergeSelected != null) {
                    IconButton(onClick = onMergeSelected) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.CallMerge,
                            contentDescription = stringResource(R.string.action_merge),
                        )
                    }
                }
                if (onMoveToFolder != null) {
                    IconButton(onClick = onMoveToFolder) {
                        Icon(
                            imageVector = FolderIcons.resolveIcon(null),
                            contentDescription = stringResource(R.string.folders_move_to_folder),
                        )
                    }
                }
                if (onSetExpirySelected != null) {
                    IconButton(onClick = onSetExpirySelected) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = stringResource(R.string.action_expire_in),
                        )
                    }
                }
                IconButton(onClick = onTrashSelected) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.action_trash),
                    )
                }
                IconButton(onClick = { showSelectionMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_actions),
                    )
                }
                DropdownMenu(
                    expanded = showSelectionMenu,
                    onDismissRequest = { showSelectionMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_select_all)) },
                        leadingIcon = {
                            Icon(Icons.Default.SelectAll, contentDescription = null)
                        },
                        onClick = {
                            showSelectionMenu = false
                            onSelectAll()
                        },
                    )
                    if (onCopyAllSelected != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_copy_all)) },
                            leadingIcon = {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                            },
                            onClick = {
                                showSelectionMenu = false
                                onCopyAllSelected()
                            },
                        )
                    }
                    if (onShareSelected != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share)) },
                            leadingIcon = {
                                Icon(Icons.Default.Share, contentDescription = null)
                            },
                            onClick = {
                                showSelectionMenu = false
                                onShareSelected()
                            },
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchTopAppBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onCloseSearch) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_navigate_back),
                )
            }
        },
        title = {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        onSearchSubmit(query)
                        keyboardController?.hide()
                    },
                ),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_clear_search),
                    )
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun DateFilterChipRow(
    selectedDateFilter: DateFilter,
    onDateFilterChange: (DateFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filters = listOf(
        DateFilter.ANY to R.string.filter_date_any,
        DateFilter.TODAY to R.string.filter_date_today,
        DateFilter.LAST_7_DAYS to R.string.filter_date_7_days,
        DateFilter.LAST_30_DAYS to R.string.filter_date_30_days,
    )

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(filters, key = { it.first.name }) { (dateFilter, labelRes) ->
            FilterChip(
                selected = selectedDateFilter == dateFilter,
                onClick = { onDateFilterChange(dateFilter) },
                label = { Text(text = stringResource(labelRes)) },
                colors = FilterChipDefaults.filterChipColors(),
            )
        }
    }
}

@Composable
internal fun RecentSearchesView(
    recentSearches: List<String>,
    onSelectSearch: (String) -> Unit,
    onRemoveSearch: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.recent_searches_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onClearAll) {
                Text(
                    text = stringResource(R.string.action_clear_recent_searches),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(recentSearches, key = { it }) { query ->
                InputChip(
                    selected = false,
                    onClick = { onSelectSearch(query) },
                    label = { Text(query) },
                    trailingIcon = {
                        IconButton(
                            onClick = { onRemoveSearch(query) },
                            modifier = Modifier.size(18.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(
                                    R.string.cd_remove_recent_search,
                                    query,
                                ),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun FilterChipRow(
    currentFilter: ClipFilter,
    onFilterChange: (ClipFilter) -> Unit,
) {
    val filters = listOf(
        ClipFilter.ALL to R.string.filter_all,
        ClipFilter.PINNED to R.string.filter_pinned,
        ClipFilter.FAVORITES to R.string.filter_favorites,
        ClipFilter.OTP to R.string.filter_otp,
        ClipFilter.URL to R.string.filter_url,
        ClipFilter.PHONE to R.string.filter_phone,
        ClipFilter.EMAIL to R.string.filter_email,
        ClipFilter.UPI to R.string.filter_upi,
        ClipFilter.TRASH to R.string.filter_trash,
    )

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        items(filters, key = { it.first.name }) { (filter, labelRes) ->
            val isSelected = currentFilter == filter
            FilterChip(
                selected = isSelected,
                onClick = { onFilterChange(filter) },
                label = { Text(stringResource(labelRes)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }
    }
}

@Composable
internal fun FolderFilterChipRow(
    folders: List<FolderWithCount>,
    selectedFolderId: Long?,
    onSelectFolderId: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (folders.isEmpty()) return

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        item(key = "all_folders") {
            FilterChip(
                selected = selectedFolderId == null,
                onClick = { onSelectFolderId(null) },
                label = { Text(stringResource(R.string.folders_all_items)) },
            )
        }

        item(key = "no_folder") {
            FilterChip(
                selected = selectedFolderId == -1L,
                onClick = { onSelectFolderId(if (selectedFolderId == -1L) null else -1L) },
                label = { Text(stringResource(R.string.folders_no_folder)) },
            )
        }

        items(folders, key = { it.folder.id }) { item ->
            val folder = item.folder
            val isSelected = selectedFolderId == folder.id
            val style = resolveFolderStyle(folder.colorHex)

            FilterChip(
                selected = isSelected,
                onClick = { onSelectFolderId(if (isSelected) null else folder.id) },
                leadingIcon = {
                    Icon(
                        imageVector = FolderIcons.resolveIcon(folder.iconKey),
                        contentDescription = null,
                        tint = if (isSelected) style.accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(folder.name)
                        if (item.count > 0) {
                            Text(
                                text = "(${item.count})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        }
    }
}

internal fun shareClip(context: Context, content: String) {
    val sendIntent = Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_TEXT, content)
        type = "text/plain"
    }
    val shareIntent = Intent.createChooser(sendIntent, null)
    context.launchSafely(shareIntent)
}

