package com.clipvault.app.features.health

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R

/**
 * Animated circular score gauge displaying overall vault security rating.
 */
@Composable
fun HealthScoreGauge(
    score: Int?,
    modifier: Modifier = Modifier,
) {
    val targetProgress = (score ?: 0) / 100f
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 800),
        label = "health_score_animation",
    )

    val progressColor = when {
        score == null -> MaterialTheme.colorScheme.outlineVariant
        score >= 90 -> MaterialTheme.colorScheme.primary
        score >= 70 -> MaterialTheme.colorScheme.secondary
        score >= 40 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val gaugeDescription = score?.let {
        stringResource(R.string.vault_health_score_label) + ": $it"
    } ?: stringResource(R.string.vault_health_score_empty)

    Box(
        modifier = modifier
            .size(140.dp)
            .semantics { contentDescription = gaugeDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(130.dp)) {
            val strokeWidth = 12.dp.toPx()
            // Background track
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            // Progress arc
            if (score != null) {
                drawArc(
                    color = progressColor,
                    startAngle = 135f,
                    sweepAngle = 270f * animatedProgress,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = score?.toString() ?: "—",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = progressColor,
            )
            Text(
                text = stringResource(R.string.vault_health_score_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Status badge pill reflecting the categorical security state.
 */
@Composable
fun HealthStatusBadge(
    score: Int?,
    modifier: Modifier = Modifier,
) {
    val (labelRes, containerColor, contentColor) = when {
        score == null -> Triple(
            R.string.vault_health_score_empty,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        score >= 90 -> Triple(
            R.string.vault_health_status_excellent,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        score >= 70 -> Triple(
            R.string.vault_health_status_good,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        score >= 40 -> Triple(
            R.string.vault_health_status_needs_attention,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        else -> Triple(
            R.string.vault_health_status_at_risk,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/**
 * Transparent notice clarifying offline limitations.
 */
@Composable
fun HealthOfflineNotice(
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.vault_health_offline_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Horizontal row of category filter chips.
 */
@Composable
fun HealthFilterChipsRow(
    selectedFilter: HealthIssueFilter,
    issueCounts: Map<HealthIssueFilter, Int>,
    onFilterSelected: (HealthIssueFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filters = HealthIssueFilter.entries

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(filters) { filter ->
            val count = issueCounts[filter] ?: 0
            val label = when (filter) {
                HealthIssueFilter.ALL -> stringResource(R.string.vault_health_filter_all)
                HealthIssueFilter.WEAK -> stringResource(R.string.vault_health_filter_weak)
                HealthIssueFilter.COMMON -> stringResource(R.string.vault_health_filter_common)
                HealthIssueFilter.REUSED -> stringResource(R.string.vault_health_filter_reused)
                HealthIssueFilter.OLD -> stringResource(R.string.vault_health_filter_old)
                HealthIssueFilter.INSECURE_URL -> stringResource(R.string.vault_health_filter_insecure_url)
                HealthIssueFilter.IGNORED -> stringResource(R.string.vault_health_filter_ignored)
            }

            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onFilterSelected(filter) },
                label = { Text("$label ($count)") },
                modifier = Modifier.testTag("health_filter_${filter.name.lowercase()}"),
            )
        }
    }
}

/**
 * Presentation card for an individual security issue with remediation actions.
 */
@Composable
fun HealthIssueCard(
    issue: HealthIssue,
    isIgnored: Boolean,
    onFix: () -> Unit,
    onIgnore: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expandedReused by remember { mutableStateOf(false) }

    val icon: ImageVector = when (issue.type) {
        IssueType.WEAK -> Icons.Default.Warning
        IssueType.COMMON -> Icons.Default.Error
        IssueType.REUSED -> Icons.Default.LockReset
        IssueType.DUPLICATE_ENTRY -> Icons.Default.Key
        IssueType.OLD -> Icons.Default.Schedule
        IssueType.INSECURE_URL -> Icons.Default.LinkOff
        IssueType.NO_TOTP -> Icons.Default.Shield
    }

    val iconTint: Color = when (issue.severity) {
        IssueSeverity.CRITICAL -> MaterialTheme.colorScheme.error
        IssueSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
        IssueSeverity.INFO -> MaterialTheme.colorScheme.secondary
    }

    val typeLabel = when (issue.type) {
        IssueType.WEAK -> stringResource(R.string.vault_health_issue_weak)
        IssueType.COMMON -> stringResource(R.string.vault_health_issue_common)
        IssueType.REUSED -> stringResource(R.string.vault_health_issue_reused)
        IssueType.DUPLICATE_ENTRY -> stringResource(R.string.vault_health_issue_duplicate)
        IssueType.OLD -> stringResource(R.string.vault_health_issue_old)
        IssueType.INSECURE_URL -> stringResource(R.string.vault_health_issue_insecure_url)
        IssueType.NO_TOTP -> stringResource(R.string.vault_health_issue_no_totp)
    }

    val description = when (issue.type) {
        IssueType.WEAK -> stringResource(R.string.vault_health_issue_weak_desc)
        IssueType.COMMON -> stringResource(R.string.vault_health_issue_common_desc)
        IssueType.REUSED -> stringResource(
            R.string.vault_health_issue_reused_desc,
            issue.details.groupSize ?: 2,
        )
        IssueType.DUPLICATE_ENTRY -> stringResource(R.string.vault_health_issue_duplicate_desc)
        IssueType.OLD -> {
            val age = issue.details.ageDays ?: 0
            if (issue.details.isApproximateAge) {
                stringResource(R.string.vault_health_issue_old_approx_desc, age)
            } else {
                stringResource(R.string.vault_health_issue_old_desc, age)
            }
        }
        IssueType.INSECURE_URL -> stringResource(
            R.string.vault_health_issue_insecure_url_desc,
            issue.details.insecureUrl.orEmpty(),
        )
        IssueType.NO_TOTP -> stringResource(R.string.vault_health_issue_no_totp_desc)
    }

    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("health_issue_card_${issue.key}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = issue.entryTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = iconTint,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (issue.type == IssueType.REUSED && issue.details.otherEntryTitles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clickable { expandedReused = !expandedReused }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.vault_health_reused_other_entries,
                            issue.details.otherEntryTitles.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        imageVector = if (expandedReused) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }

                AnimatedVisibility(visible = expandedReused) {
                    Column(modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
                        for (other in issue.details.otherEntryTitles) {
                            Text(
                                text = "• $other",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isIgnored) {
                    OutlinedButton(
                        onClick = onRestore,
                        modifier = Modifier.testTag("health_issue_restore_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.vault_health_restore))
                    }
                } else {
                    TextButton(
                        onClick = onIgnore,
                        modifier = Modifier.testTag("health_issue_ignore_btn"),
                    ) {
                        Text(stringResource(R.string.vault_health_ignore))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onFix,
                        modifier = Modifier.testTag("health_issue_fix_btn"),
                    ) {
                        Text(stringResource(R.string.vault_health_fix))
                    }
                }
            }
        }
    }
}

/**
 * Empty state view when security audit finds zero vulnerabilities.
 */
@Composable
fun HealthEmptyView(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.vault_health_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.vault_health_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Empty state view when no credentials exist in the vault to inspect.
 */
@Composable
fun HealthNoLoginsView(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Security,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.vault_health_no_logins_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.vault_health_no_logins_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

