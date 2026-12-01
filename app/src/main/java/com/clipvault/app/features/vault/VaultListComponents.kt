package com.clipvault.app.features.vault

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clipvault.app.R
import com.clipvault.app.features.health.HealthReport

@Composable
fun VaultEmptyState(
    isSearch: Boolean,
    searchQuery: String = "",
    onAddFirstEntry: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val icon = if (isSearch) Icons.Default.SearchOff else Icons.Default.Lock
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
        )

        Spacer(modifier = Modifier.height(16.dp))

        val title = if (isSearch) {
            stringResource(R.string.vault_search_empty_title)
        } else {
            stringResource(R.string.vault_empty_title)
        }

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(8.dp))

        val desc = if (isSearch) {
            stringResource(R.string.vault_search_empty_desc, searchQuery)
        } else {
            stringResource(R.string.vault_empty_desc)
        }

        Text(
            text = desc,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        if (!isSearch) {
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onAddFirstEntry) {
                Icon(imageVector = Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text(stringResource(R.string.vault_empty_add_first))
            }
        }
    }
}

@Composable
fun VaultTypeFilterChips(
    selectedFilter: VaultFilter,
    onFilterSelected: (VaultFilter) -> Unit,
    typeCounts: Map<VaultEntryType, Int>,
    totalCount: Int,
    favoritesCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VaultFilter.entries.forEach { filter ->
            val count = when {
                filter == VaultFilter.ALL -> totalCount
                filter == VaultFilter.FAVORITES -> favoritesCount
                filter.type != null -> typeCounts[filter.type] ?: 0
                else -> 0
            }

            val label = stringResource(filter.labelRes)
            val chipText = if (count > 0) "$label ($count)" else label

            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onFilterSelected(filter) },
                label = { Text(chipText) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VaultEntryItem(
    summary: VaultEntrySummary,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveToTrash: () -> Unit,
    modifier: Modifier = Modifier,
    onMoveToFolder: (() -> Unit)? = null,
) {
    var showMenu by remember { mutableStateOf(false) }

    val favoriteActionLabel = stringResource(
        if (summary.isFavorite) R.string.vault_action_unfavorite else R.string.vault_action_favorite,
    )
    val trashActionLabel = stringResource(R.string.vault_action_move_to_trash)
    val moveToFolderActionLabel = stringResource(R.string.folders_move_to_folder)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showMenu = true },
            )
            .semantics {
                val actions = mutableListOf(
                    CustomAccessibilityAction(favoriteActionLabel) {
                        onToggleFavorite()
                        true
                    },
                    CustomAccessibilityAction(trashActionLabel) {
                        onMoveToTrash()
                        true
                    },
                )
                if (onMoveToFolder != null) {
                    actions.add(
                        CustomAccessibilityAction(moveToFolderActionLabel) {
                            onMoveToFolder()
                            true
                        },
                    )
                }
                customActions = actions
            },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultTypeIcon(type = summary.type, isCorrupted = summary.isCorrupted)

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = summary.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )

                    if (summary.isCorrupted) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = stringResource(R.string.vault_corrupted_badge),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                if (!summary.subtitle.isNullOrBlank()) {
                    Text(
                        text = summary.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (summary.isFavorite) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = stringResource(R.string.vault_action_unfavorite),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (summary.isFavorite) {
                                    R.string.vault_action_unfavorite
                                } else {
                                    R.string.vault_action_favorite
                                },
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (summary.isFavorite) Icons.Default.StarBorder else Icons.Default.Star,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        showMenu = false
                        onToggleFavorite()
                    },
                )
                if (onMoveToFolder != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folders_move_to_folder)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Label,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            showMenu = false
                            onMoveToFolder()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.vault_action_move_to_trash)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        showMenu = false
                        onMoveToTrash()
                    },
                )
            }
        }
    }
}

@Composable
fun VaultTypeIcon(
    type: VaultEntryType,
    isCorrupted: Boolean,
    modifier: Modifier = Modifier,
) {
    val (icon, containerColor, iconColor) = when {
        isCorrupted -> Triple(
            Icons.Default.Warning,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        type == VaultEntryType.LOGIN -> Triple(
            Icons.Default.Key,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        type == VaultEntryType.SECURE_NOTE -> Triple(
            Icons.Default.Description,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        type == VaultEntryType.CARD -> Triple(
            Icons.Default.CreditCard,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        type == VaultEntryType.WIFI -> Triple(
            Icons.Default.Wifi,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        type == VaultEntryType.IDENTITY -> Triple(
            Icons.Default.Badge,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        else -> Triple(
            Icons.Default.Key,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultTypePickerSheet(
    onSelectType: (VaultEntryType) -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.vault_add_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp),
            )

            val types = listOf(
                Pair(VaultEntryType.LOGIN, Pair(R.string.vault_type_login, R.string.vault_type_login_desc)),
                Pair(
                    VaultEntryType.SECURE_NOTE,
                    Pair(R.string.vault_type_secure_note, R.string.vault_type_secure_note_desc),
                ),
                Pair(VaultEntryType.CARD, Pair(R.string.vault_type_card, R.string.vault_type_card_desc)),
                Pair(VaultEntryType.WIFI, Pair(R.string.vault_type_wifi, R.string.vault_type_wifi_desc)),
                Pair(VaultEntryType.IDENTITY, Pair(R.string.vault_type_identity, R.string.vault_type_identity_desc)),
            )

            types.forEach { (type, textRes) ->
                val (titleRes, descRes) = textRes
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectType(type)
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VaultTypeIcon(type = type, isCorrupted = false)

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(titleRes),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Summary card displayed at the top of the vault list presenting security health status.
 */
@Composable
fun VaultHealthSummaryCard(
    report: HealthReport?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("vault_health_summary_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon = if (report != null && (report.score ?: 0) >= 80) {
                Icons.Default.Security
            } else {
                Icons.Default.Shield
            }
            val iconTint = when {
                report == null -> MaterialTheme.colorScheme.primary
                (report.score ?: 0) >= 90 -> MaterialTheme.colorScheme.primary
                (report.score ?: 0) >= 70 -> MaterialTheme.colorScheme.secondary
                (report.score ?: 0) >= 40 -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.error
            }

            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(28.dp),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.vault_health_summary_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                val subtitle = when {
                    report == null -> stringResource(R.string.vault_health_summary_card_action)
                    report.score != null -> {
                        val activeIssues = report.issues.size
                        if (activeIssues > 0) {
                            pluralStringResource(
                                R.plurals.vault_health_issues_count,
                                activeIssues,
                                activeIssues,
                            )
                        } else {
                            stringResource(R.string.vault_health_summary_card_clean, report.score)
                        }
                    }
                    else -> stringResource(R.string.vault_health_score_empty)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (report == null) {
                FilledTonalButton(
                    onClick = onClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.vault_health_summary_card_action),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}


