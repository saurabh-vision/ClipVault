package com.clipvault.app.features.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.ui.theme.ClipVaultTheme

/**
 * Confirmation dialog required before opening any external UPI payment application.
 * Displays payee VPA, payee name (if present), and amount (if present); never pre-fills amounts.
 */
@Composable
fun UpiConfirmDialog(
    info: UpiPaymentInfo,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.AccountBalanceWallet,
                contentDescription = null,
            )
        },
        title = { Text(stringResource(R.string.smart_action_upi_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.smart_action_upi_payee_id, info.payeeAddress),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                if (!info.payeeName.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.smart_action_upi_payee_name, info.payeeName),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (!info.amount.isNullOrBlank()) {
                    val currency = info.currency ?: "INR"
                    Text(
                        text = stringResource(R.string.smart_action_upi_amount, info.amount, currency),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.smart_action_upi_amount_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.smart_action_upi_confirm_cta))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Heuristic warning dialog presented when an outbound URL matches local lookalike rules
 * (punycode, mixed scripts, userinfo `@`, raw IP host, or non-standard port).
 */
@Composable
fun LookalikeLinkDialog(
    assessment: UrlAssessment,
    onConfirmOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = { Text(stringResource(R.string.smart_action_lookalike_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (assessment.displayHost.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.smart_action_lookalike_host, assessment.displayHost),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                Text(
                    text = stringResource(R.string.smart_action_lookalike_intro),
                    style = MaterialTheme.typography.bodySmall,
                )
                assessment.risks.forEach { risk ->
                    Text(
                        text = stringResource(urlRiskLabelRes(risk)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirmOpen) {
                Text(stringResource(R.string.smart_action_lookalike_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Bottom sheet presenting all clip smart actions alongside Text Tools and standard clip actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun MoreActionsSheet(
    clip: Clip,
    smartActions: List<SmartAction>,
    onSmartActionClick: (SmartAction) -> Unit,
    onOpenTextTools: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onMoveToFolder: () -> Unit,
    onSetExpiry: () -> Unit,
    onTrash: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = ClipVaultTheme.spacing.lg),
        ) {
            Text(
                text = stringResource(R.string.smart_action_more_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(
                    horizontal = ClipVaultTheme.spacing.md,
                    vertical = ClipVaultTheme.spacing.xs,
                ),
            )

            smartActions.forEach { action ->
                ListItem(
                    headlineContent = { Text(smartActionLabel(action.type)) },
                    supportingContent = action.secondaryValue?.let { value ->
                        { Text(value, maxLines = 1) }
                    },
                    leadingContent = {
                        Icon(imageVector = smartActionIcon(action.type), contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onSmartActionClick(action)
                    },
                )
            }

            if (!clip.isSensitive) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.smart_action_text_tools)) },
                    leadingContent = {
                        Icon(imageVector = Icons.Default.Build, contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onOpenTextTools()
                    },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = ClipVaultTheme.spacing.xs))

            ListItem(
                headlineContent = {
                    Text(
                        stringResource(
                            if (clip.isPinned) R.string.action_unpin else R.string.action_pin,
                        ),
                    )
                },
                leadingContent = { Icon(Icons.Default.PushPin, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onTogglePin()
                },
            )
            ListItem(
                headlineContent = {
                    Text(
                        stringResource(
                            if (clip.isFavorite) R.string.action_unfavorite else R.string.action_favorite,
                        ),
                    )
                },
                leadingContent = {
                    Icon(
                        if (clip.isFavorite) Icons.Default.FavoriteBorder else Icons.Default.Favorite,
                        contentDescription = null,
                    )
                },
                modifier = Modifier.clickable {
                    onDismiss()
                    onToggleFavorite()
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_copy)) },
                leadingContent = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onCopy()
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_share)) },
                leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onShare()
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.folders_move_to_folder)) },
                leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onMoveToFolder()
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_expire_in)) },
                leadingContent = { Icon(Icons.Default.Schedule, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onSetExpiry()
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_trash)) },
                leadingContent = { Icon(Icons.Default.Delete, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onTrash()
                },
            )
        }
    }
}

/**
 * Multi-select Merge sheet producing a combined text block from selected non-sensitive clips
 * with configurable order, separator, trimming, and duplicate removal.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MergeSheet(
    selectedClips: List<Clip>,
    onCopyMerged: (String) -> Unit,
    onShareMerged: (String) -> Unit,
    onSaveMergedAsClip: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var config by remember { mutableStateOf(MergeConfig()) }
    val mergeResult = remember(selectedClips, config) {
        MergeUtils.mergeClips(selectedClips, config)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ClipVaultTheme.spacing.md)
                .padding(bottom = ClipVaultTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.merge_sheet_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )

            Text(
                text = stringResource(R.string.merge_order_label),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MergeOrder.entries.forEach { order ->
                    FilterChip(
                        selected = config.order == order,
                        onClick = { config = config.copy(order = order) },
                        label = { Text(mergeOrderLabel(order)) },
                    )
                }
            }

            Text(
                text = stringResource(R.string.merge_separator_label),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MergeSeparator.entries.forEach { sep ->
                    FilterChip(
                        selected = config.separator == sep,
                        onClick = { config = config.copy(separator = sep) },
                        label = { Text(mergeSeparatorLabel(sep)) },
                    )
                }
            }

            if (config.separator == MergeSeparator.CUSTOM) {
                OutlinedTextField(
                    value = config.customSeparator,
                    onValueChange = { raw ->
                        config = config.copy(
                            customSeparator = raw.take(ToolsConstants.MAX_CUSTOM_SEPARATOR_LENGTH),
                        )
                    },
                    label = { Text(stringResource(R.string.merge_custom_sep_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { config = config.copy(trimEach = !config.trimEach) },
            ) {
                Checkbox(
                    checked = config.trimEach,
                    onCheckedChange = { config = config.copy(trimEach = it) },
                )
                Text(stringResource(R.string.merge_trim_each))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { config = config.copy(removeDuplicates = !config.removeDuplicates) },
            ) {
                Checkbox(
                    checked = config.removeDuplicates,
                    onCheckedChange = { config = config.copy(removeDuplicates = it) },
                )
                Text(stringResource(R.string.merge_remove_duplicates))
            }

            if (mergeResult.skippedSensitiveCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.merge_sensitive_skipped,
                            mergeResult.skippedSensitiveCount,
                            mergeResult.skippedSensitiveCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (mergeResult.truncatedByCountLimit || mergeResult.truncatedByCharLimit) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.merge_limit_warning, ToolsConstants.MAX_MERGE_CLIPS),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.merge_preview_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (mergeResult.mergedCount == 0) {
                            stringResource(R.string.merge_nothing_to_merge)
                        } else {
                            mergeResult.text.take(ToolsConstants.PREVIEW_DIFF_LIMIT)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .heightIn(max = 160.dp),
                    )
                }
            }

            val canExport = mergeResult.mergedCount > 0 && mergeResult.text.isNotEmpty()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = {
                        onCopyMerged(mergeResult.text)
                        onDismiss()
                    },
                    enabled = canExport,
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(stringResource(R.string.action_copy))
                }
                OutlinedButton(
                    onClick = {
                        onShareMerged(mergeResult.text)
                        onDismiss()
                    },
                    enabled = canExport,
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(stringResource(R.string.action_share))
                }
                OutlinedButton(
                    onClick = {
                        onSaveMergedAsClip(mergeResult.text)
                        onDismiss()
                    },
                    enabled = canExport,
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(stringResource(R.string.tools_save_as_new_clip))
                }
            }
        }
    }
}

@Composable
fun smartActionLabel(type: SmartActionType): String = when (type) {
    SmartActionType.OPEN_LINK -> stringResource(R.string.smart_action_open_link)
    SmartActionType.COPY_CLEAN_LINK -> stringResource(R.string.smart_action_copy_clean_link)
    SmartActionType.DIAL -> stringResource(R.string.smart_action_dial)
    SmartActionType.SEND_SMS -> stringResource(R.string.smart_action_send_sms)
    SmartActionType.SEND_EMAIL -> stringResource(R.string.smart_action_send_email)
    SmartActionType.UPI_PAY -> stringResource(R.string.smart_action_upi_pay)
    SmartActionType.TRACK_UPS -> stringResource(R.string.smart_action_track_ups)
    SmartActionType.OPEN_COORDINATES -> stringResource(R.string.smart_action_open_coordinates)
    SmartActionType.SEARCH_MAPS -> stringResource(R.string.smart_action_search_maps)
}

fun smartActionIcon(type: SmartActionType): ImageVector = when (type) {
    SmartActionType.OPEN_LINK -> Icons.Default.OpenInBrowser
    SmartActionType.COPY_CLEAN_LINK -> Icons.Default.FilterAlt
    SmartActionType.DIAL -> Icons.Default.Phone
    SmartActionType.SEND_SMS -> Icons.Default.Sms
    SmartActionType.SEND_EMAIL -> Icons.Default.Email
    SmartActionType.UPI_PAY -> Icons.Default.AccountBalanceWallet
    SmartActionType.TRACK_UPS -> Icons.Default.LocalShipping
    SmartActionType.OPEN_COORDINATES, SmartActionType.SEARCH_MAPS -> Icons.Default.Map
}

private fun urlRiskLabelRes(risk: UrlRisk): Int = when (risk) {
    UrlRisk.PUNYCODE_HOST -> R.string.smart_action_risk_punycode
    UrlRisk.MIXED_SCRIPT_HOST -> R.string.smart_action_risk_mixed_script
    UrlRisk.USERINFO_IN_URL -> R.string.smart_action_risk_userinfo
    UrlRisk.IP_HOST -> R.string.smart_action_risk_ip_host
    UrlRisk.NON_STANDARD_PORT -> R.string.smart_action_risk_non_standard_port
}

@Composable
private fun mergeOrderLabel(order: MergeOrder): String = when (order) {
    MergeOrder.SELECTION_ORDER -> stringResource(R.string.merge_order_selection)
    MergeOrder.CHRONOLOGICAL_NEWEST_FIRST -> stringResource(R.string.merge_order_newest)
    MergeOrder.CHRONOLOGICAL_OLDEST_FIRST -> stringResource(R.string.merge_order_oldest)
}

@Composable
private fun mergeSeparatorLabel(sep: MergeSeparator): String = when (sep) {
    MergeSeparator.NEWLINE -> stringResource(R.string.merge_sep_newline)
    MergeSeparator.DOUBLE_NEWLINE -> stringResource(R.string.merge_sep_double_newline)
    MergeSeparator.SPACE -> stringResource(R.string.merge_sep_space)
    MergeSeparator.COMMA_SPACE -> stringResource(R.string.merge_sep_comma)
    MergeSeparator.CUSTOM -> stringResource(R.string.merge_sep_custom)
}

