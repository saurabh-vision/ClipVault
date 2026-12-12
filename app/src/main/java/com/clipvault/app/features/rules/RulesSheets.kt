package com.clipvault.app.features.rules

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.ClipSource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TestRulesCard(
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    sampleText: String,
    source: ClipSource,
    testResult: RuleTestResult?,
    folderNames: Map<Long, String>,
    onSampleTextChange: (String) -> Unit,
    onSourceChange: (ClipSource) -> Unit,
    onClear: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("test_rules_panel"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.rules_test_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.rules_test_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = source == ClipSource.KEYBOARD,
                            onClick = { onSourceChange(ClipSource.KEYBOARD) },
                            label = { Text(stringResource(R.string.rules_test_source_keyboard)) },
                        )
                        FilterChip(
                            selected = source == ClipSource.SHARE,
                            onClick = { onSourceChange(ClipSource.SHARE) },
                            label = { Text(stringResource(R.string.rules_test_source_share)) },
                        )
                    }

                    OutlinedTextField(
                        value = sampleText,
                        onValueChange = onSampleTextChange,
                        label = { Text(stringResource(R.string.rules_test_input_label)) },
                        trailingIcon = if (sampleText.isNotEmpty()) {
                            {
                                IconButton(onClick = onClear) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.action_clear),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (testResult != null) {
                        TestRulesOutcomeSummary(testResult = testResult, folderNames = folderNames)
                    }
                }
            }
        }
    }
}

@Composable
private fun TestRulesOutcomeSummary(
    testResult: RuleTestResult,
    folderNames: Map<Long, String>,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(
                R.string.rules_test_detected,
                testResult.classification.type.name,
                RuleFormatter.formatHint(testResult.classification.sensitivity),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = if (testResult.matchedRuleNames.isEmpty()) {
                stringResource(R.string.rules_test_no_match)
            } else {
                stringResource(
                    R.string.rules_test_matched,
                    testResult.matchedRuleNames.joinToString(", "),
                )
            },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
        val saveStatus = when {
            testResult.outcome.dontSave ->
                stringResource(R.string.rules_test_outcome_dont_save)
            testResult.outcome.dontSaveOverridden ->
                stringResource(R.string.rules_test_outcome_overridden)
            else ->
                stringResource(R.string.rules_test_outcome_save)
        }
        Text(
            text = saveStatus,
            style = MaterialTheme.typography.bodySmall,
            color = if (testResult.outcome.dontSave) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
        )
        val folderName = testResult.outcome.folderId?.let { folderNames[it] }
        if (folderName != null) {
            Text(
                text = stringResource(R.string.rules_test_folder, folderName),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        testResult.effectiveExpireDurationMillis?.let { duration ->
            Text(
                text = stringResource(
                    R.string.rules_test_expiry,
                    RuleFormatter.formatDuration(duration),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (testResult.effectiveSensitive) {
            Text(
                text = stringResource(R.string.rules_test_sensitive),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun EmptyRulesCard(
    onCreateRule: () -> Unit,
    onOpenPresets: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Rule,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.rules_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.rules_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenPresets) {
                    Text(stringResource(R.string.rules_presets_button))
                }
                Button(onClick = onCreateRule) {
                    Text(stringResource(R.string.rules_create_button))
                }
            }
        }
    }
}

@Composable
internal fun RulePresetsSheetContent(
    onSelectPreset: (RulePreset) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.rules_presets_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.rules_presets_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))

        PresetRow(
            title = stringResource(R.string.rules_preset_skip_reset_title),
            description = stringResource(R.string.rules_preset_skip_reset_desc),
            onClick = { onSelectPreset(RulePreset.SKIP_RESET_LINKS) },
        )
        PresetRow(
            title = stringResource(R.string.rules_preset_mask_financial_title),
            description = stringResource(R.string.rules_preset_mask_financial_desc),
            onClick = { onSelectPreset(RulePreset.MASK_FINANCIAL_SENSITIVE) },
        )
        PresetRow(
            title = stringResource(R.string.rules_preset_tracking_title),
            description = stringResource(R.string.rules_preset_tracking_desc),
            onClick = { onSelectPreset(RulePreset.EXPIRE_TRACKING_7D) },
        )
        PresetRow(
            title = stringResource(R.string.rules_preset_finance_title),
            description = stringResource(R.string.rules_preset_finance_desc),
            onClick = { onSelectPreset(RulePreset.FINANCE_UPI_IFSC) },
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PresetRow(
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun OtpExpiryPickerDialog(
    current: OtpExpiry,
    onSelect: (OtpExpiry) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_otp_expiry_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.rules_otp_expiry_helper),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                OtpExpiry.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == current, onClick = { onSelect(option) })
                        Text(
                            text = formatOtpExpiryLabel(option),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun formatOtpExpiryLabel(expiry: OtpExpiry): String = when (expiry) {
    OtpExpiry.MIN_5 -> stringResource(R.string.otp_expiry_5m)
    OtpExpiry.MIN_10 -> stringResource(R.string.otp_expiry_10m)
    OtpExpiry.MIN_30 -> stringResource(R.string.otp_expiry_30m)
    OtpExpiry.MIN_60 -> stringResource(R.string.otp_expiry_1h)
    OtpExpiry.NEVER -> stringResource(R.string.otp_expiry_never)
}

