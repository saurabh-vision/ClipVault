package com.clipvault.app.features.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.ClipVaultTopBar
import com.clipvault.app.ui.components.EmptyState
import com.clipvault.app.ui.components.PlaceholderScreen
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.ui.theme.ClipVaultTheme

/**
 * Local statistics, clipboard metrics, and privacy health check screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    onBackClick: () -> Unit,
    onNavigateToShareCard: (StatsPeriod) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = ClipVaultTheme.spacing

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ClipVaultTopBar(
                title = stringResource(R.string.title_stats),
                onBackClick = onBackClick,
            )
        },
    ) { padding ->
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.totalActiveClips == 0 && state.templateCount == 0 && state.trashClips == 0) {
            EmptyState(
                icon = Icons.Default.BarChart,
                message = stringResource(R.string.stats_empty_message),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                // 1. Period Selector Tabs
                item {
                    val periods = listOf(
                        StatsPeriod.THIS_MONTH to stringResource(R.string.stats_period_this_month),
                        StatsPeriod.LAST_MONTH to stringResource(R.string.stats_period_last_month),
                        StatsPeriod.ALL_TIME to stringResource(R.string.stats_period_all_time),
                    )
                    val selectedIndex = periods.indexOfFirst { it.first == state.selectedPeriod }.coerceAtLeast(0)

                    PrimaryTabRow(selectedTabIndex = selectedIndex) {
                        periods.forEachIndexed { index, (period, label) ->
                            Tab(
                                selected = selectedIndex == index,
                                onClick = { viewModel.selectPeriod(period) },
                                text = { Text(label) },
                            )
                        }
                    }
                }

                // 2. Telemetry Status / Paused Banner
                if (!state.isEnabled) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(spacing.md),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.stats_counters_paused),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                TextButton(onClick = { viewModel.setShowDeleteDialog(true) }) {
                                    Text(stringResource(R.string.stats_setting_delete_counters))
                                }
                            }
                        }
                    }
                }

                // 3. Metric Tiles
                item {
                    val totals = state.periodTotals
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            MetricTile(
                                title = stringResource(R.string.stats_tile_captured),
                                count = totals.captured,
                                icon = Icons.Default.ContentPaste,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                title = stringResource(R.string.stats_tile_merged),
                                count = totals.merged,
                                icon = Icons.Default.ContentCopy,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            MetricTile(
                                title = stringResource(R.string.stats_tile_expired),
                                count = totals.expiredDeleted,
                                icon = Icons.Default.Timer,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                title = stringResource(R.string.stats_tile_auto_cleared),
                                count = totals.clipboardAutoCleared,
                                icon = Icons.Default.CleaningServices,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            MetricTile(
                                title = stringResource(R.string.stats_tile_sensitive_blocked),
                                count = totals.sensitiveBlocked,
                                icon = Icons.Default.Security,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                title = stringResource(R.string.stats_tile_shared),
                                count = totals.shared,
                                icon = Icons.Default.Share,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // 4. Local Database & Collection Aggregates
                item {
                    Text(
                        text = stringResource(R.string.stats_section_db),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = spacing.xs),
                    )
                }

                item {
                    ElevatedCard(shape = RoundedCornerShape(12.dp)) {
                        Column(
                            modifier = Modifier.padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            DbStatRow(
                                icon = Icons.Default.ContentPaste,
                                label = stringResource(R.string.stats_db_active),
                                value = "${state.totalActiveClips}",
                            )
                            DbStatRow(
                                icon = Icons.Default.PushPin,
                                label = stringResource(R.string.stats_db_pinned),
                                value = "${state.pinnedClips}",
                            )
                            DbStatRow(
                                icon = Icons.Default.Star,
                                label = stringResource(R.string.stats_db_favorites),
                                value = "${state.favoriteClips}",
                            )
                            DbStatRow(
                                icon = Icons.Default.Delete,
                                label = stringResource(R.string.stats_db_trash),
                                value = "${state.trashClips}",
                            )
                            DbStatRow(
                                icon = Icons.Default.Description,
                                label = stringResource(R.string.stats_db_templates),
                                value = "${state.templateCount}",
                            )
                            DbStatRow(
                                icon = Icons.Default.Storage,
                                label = stringResource(R.string.stats_db_storage),
                                value = state.formattedStorageSize,
                            )
                        }
                    }
                }

                // 5. Type Distribution Bar Chart & Table
                item {
                    Text(
                        text = stringResource(R.string.stats_type_distribution),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                item {
                    TypeDistributionCard(
                        typeCounts = state.typeCounts,
                        total = state.totalActiveClips,
                        showTableView = state.showTableView,
                        onToggleTableView = { viewModel.setShowTableView(!state.showTableView) },
                    )
                }

                // 6. Share Stats Card CTA
                item {
                    Button(
                        onClick = { onNavigateToShareCard(state.selectedPeriod) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(stringResource(R.string.action_share_stats_card))
                    }
                }

                // 7. Counter Settings
                item {
                    ElevatedCard(shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(spacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.stats_setting_keep_counters),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = stringResource(R.string.stats_setting_keep_counters_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = state.isEnabled,
                                    onCheckedChange = { viewModel.setKeepUsageCounters(it) },
                                )
                            }
                            Spacer(modifier = Modifier.height(spacing.sm))
                            OutlinedButton(
                                onClick = { viewModel.setShowResetDialog(true) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.stats_setting_reset_counters))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.xl))
                }
            }
        }
    }

    if (state.showResetDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.setShowResetDialog(false) },
            title = { Text(stringResource(R.string.stats_dialog_reset_title)) },
            text = { Text(stringResource(R.string.stats_dialog_reset_msg)) },
            confirmButton = {
                TextButton(onClick = { viewModel.resetCounters() }) {
                    Text(stringResource(R.string.stats_setting_reset_counters))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.setShowResetDialog(false) }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (state.showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.setShowDeleteDialog(false) },
            title = { Text(stringResource(R.string.stats_dialog_delete_title)) },
            text = { Text(stringResource(R.string.stats_dialog_delete_msg)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteCounters() }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.setShowDeleteDialog(false) }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun MetricTile(
    title: String,
    count: Long,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing
    ElevatedCard(shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(
                text = "$count",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun DbStatRow(icon: ImageVector, label: String, value: String) {
    val spacing = ClipVaultTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(spacing.xs))
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TypeDistributionCard(
    typeCounts: Map<ClipType, Int>,
    total: Int,
    showTableView: Boolean,
    onToggleTableView: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val containerColor = MaterialTheme.colorScheme.primaryContainer

    ElevatedCard(shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onToggleTableView) {
                    Text(if (showTableView) "Show Chart" else "Show as Table")
                }
            }

            if (typeCounts.isEmpty() || total == 0) {
                Text(
                    text = "No clips in history yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = spacing.md),
                )
            } else if (showTableView) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Table of clips by type" }
                        .padding(vertical = spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    typeCounts.entries.sortedByDescending { it.value }.forEach { (type, count) ->
                        val pct = (count.toFloat() / total.toFloat() * 100).toInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(type.name, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "$count ($pct%)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            } else {
                val sorted = typeCounts.entries.sortedByDescending { it.value }
                val colors = listOf(primaryColor, secondaryColor, tertiaryColor, containerColor)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .semantics { contentDescription = "Bar chart of clips by type" },
                ) {
                    var currentX = 0f
                    val totalWidth = size.width
                    val barHeight = size.height
                    sorted.forEachIndexed { index, (_, count) ->
                        val segmentWidth = (count.toFloat() / total.toFloat()) * totalWidth
                        val color = colors[index % colors.size]
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(currentX, 0f),
                            size = Size(segmentWidth, barHeight),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        )
                        currentX += segmentWidth
                    }
                }

                Spacer(modifier = Modifier.height(spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    sorted.take(4).forEachIndexed { index, (type, count) ->
                        val color = colors[index % colors.size]
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).background(color, CircleShape))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${type.name.lowercase().replaceFirstChar { it.uppercase() }}: $count",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
