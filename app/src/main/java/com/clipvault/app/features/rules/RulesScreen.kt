package com.clipvault.app.features.rules

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.ui.components.ClipVaultTopBar

@Composable
fun RulesScreen(
    onBack: () -> Unit,
    viewModel: RulesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    DisposableEffect(Unit) {
        onDispose {
            viewModel.clearTestSample()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is RulesUiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is RulesUiEvent.ShowUndoDeleteRule -> {
                    val result = snackbarHostState.showSnackbar(
                        message = context.getString(R.string.rules_deleted_snackbar, event.ruleName),
                        actionLabel = context.getString(R.string.action_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoDeleteRule()
                    }
                }
                is RulesUiEvent.ShowUndoRemovePackage -> Unit
            }
        }
    }

    RulesContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onOpenCreateRule = viewModel::openCreateRule,
        onOpenEditRule = viewModel::openEditRule,
        onDismissEditor = viewModel::dismissRuleEditor,
        onSaveRule = viewModel::saveRule,
        onToggleRuleEnabled = viewModel::toggleRuleEnabled,
        onMoveRuleUp = viewModel::moveRuleUp,
        onMoveRuleDown = viewModel::moveRuleDown,
        onDeleteRule = viewModel::deleteRule,
        onResetRules = viewModel::resetCorruptedRules,
        onApplyPreset = viewModel::applyPreset,
        onOtpExpiryChange = viewModel::setOtpExpiry,
        onTestTextChange = viewModel::onTestSampleTextChanged,
        onTestSourceChange = viewModel::onTestSourceChanged,
        onClearTestText = viewModel::clearTestSample,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesContent(
    uiState: RulesUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenCreateRule: () -> Unit,
    onOpenEditRule: (ClipRule) -> Unit,
    onDismissEditor: () -> Unit,
    onSaveRule: (ClipRule) -> Unit,
    onToggleRuleEnabled: (String) -> Unit,
    onMoveRuleUp: (String) -> Unit,
    onMoveRuleDown: (String) -> Unit,
    onDeleteRule: (String) -> Unit,
    onResetRules: () -> Unit,
    onApplyPreset: (RulePreset) -> Unit,
    onOtpExpiryChange: (OtpExpiry) -> Unit,
    onTestTextChange: (String) -> Unit,
    onTestSourceChange: (ClipSource) -> Unit,
    onClearTestText: () -> Unit,
) {
    var showPresetsSheet by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showOtpDialog by remember { mutableStateOf(false) }
    var isTestExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ClipVaultTopBar(
                title = stringResource(R.string.rules_screen_title),
                onBackClick = onBack,
                actions = {
                    TextButton(onClick = { showPresetsSheet = true }) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.rules_presets_button))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenCreateRule,
                modifier = Modifier.testTag("add_rule_fab"),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.rules_add_cd),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.rulesParseError) {
                item(key = "parse_error") {
                    CorruptedRulesCard(onResetClick = { showResetConfirm = true })
                }
            }

            item(key = "otp_expiry") {
                OtpExpiryQuickRow(
                    selected = uiState.otpExpiry,
                    onClick = { showOtpDialog = true },
                )
            }

            item(key = "test_panel") {
                TestRulesCard(
                    expanded = isTestExpanded,
                    onToggleExpand = { isTestExpanded = !isTestExpanded },
                    sampleText = uiState.testSampleText,
                    source = uiState.testSource,
                    testResult = uiState.testResult,
                    folderNames = uiState.clipFolderNamesById,
                    onSampleTextChange = onTestTextChange,
                    onSourceChange = onTestSourceChange,
                    onClear = onClearTestText,
                )
            }

            if (uiState.rules.isEmpty() && !uiState.rulesParseError) {
                item(key = "empty_rules") {
                    EmptyRulesCard(
                        onCreateRule = onOpenCreateRule,
                        onOpenPresets = { showPresetsSheet = true },
                    )
                }
            } else {
                item(key = "rules_header") {
                    Text(
                        text = stringResource(R.string.rules_list_header, uiState.rules.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                itemsIndexed(
                    items = uiState.rules,
                    key = { _, rule -> rule.id },
                ) { index, rule ->
                    RuleCardItem(
                        rule = rule,
                        index = index,
                        totalCount = uiState.rules.size,
                        summary = RuleFormatter.summarizeRule(rule, uiState.clipFolderNamesById),
                        hasMissingFolder = rule.id in uiState.missingFolderRuleIds,
                        onClick = { onOpenEditRule(rule) },
                        onToggleEnabled = { onToggleRuleEnabled(rule.id) },
                        onMoveUp = { onMoveRuleUp(rule.id) },
                        onMoveDown = { onMoveRuleDown(rule.id) },
                        onDelete = { onDeleteRule(rule.id) },
                    )
                }
            }
        }
    }

    if (uiState.isEditorOpen) {
        RuleEditorDialog(
            initialRule = uiState.editingRule,
            clipsFolders = uiState.clipsFolders,
            onSave = onSaveRule,
            onDismiss = onDismissEditor,
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(R.string.rules_reset_dialog_title)) },
            text = { Text(stringResource(R.string.rules_reset_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetRules()
                    },
                ) {
                    Text(stringResource(R.string.rules_reset_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showOtpDialog) {
        OtpExpiryPickerDialog(
            current = uiState.otpExpiry,
            onSelect = { expiry ->
                onOtpExpiryChange(expiry)
                showOtpDialog = false
            },
            onDismiss = { showOtpDialog = false },
        )
    }

    if (showPresetsSheet) {
        ModalBottomSheet(onDismissRequest = { showPresetsSheet = false }) {
            RulePresetsSheetContent(
                onSelectPreset = { preset ->
                    showPresetsSheet = false
                    onApplyPreset(preset)
                },
            )
        }
    }
}

@Composable
private fun CorruptedRulesCard(onResetClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = stringResource(R.string.rules_corrupted_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.rules_corrupted_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            OutlinedButton(onClick = onResetClick) {
                Text(stringResource(R.string.rules_reset_button))
            }
        }
    }
}

@Composable
private fun OtpExpiryQuickRow(
    selected: OtpExpiry,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_otp_expiry_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = stringResource(R.string.rules_otp_expiry_helper),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = formatOtpExpiryLabel(selected),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun RuleCardItem(
    rule: ClipRule,
    index: Int,
    totalCount: Int,
    summary: String,
    hasMissingFolder: Boolean,
    onClick: () -> Unit,
    onToggleEnabled: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val upLabel = stringResource(R.string.rules_move_up)
    val downLabel = stringResource(R.string.rules_move_down)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rule_card_${rule.id}")
            .semantics {
                customActions = buildList {
                    if (index > 0) {
                        add(CustomAccessibilityAction(upLabel) { onMoveUp(); true })
                    }
                    if (index < totalCount - 1) {
                        add(CustomAccessibilityAction(downLabel) { onMoveDown(); true })
                    }
                }
            }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = "#${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = rule.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = { onToggleEnabled() },
                )
            }

            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (hasMissingFolder) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        text = stringResource(R.string.rules_folder_missing_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onMoveUp, enabled = index > 0) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = upLabel)
                }
                IconButton(onClick = onMoveDown, enabled = index < totalCount - 1) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = downLabel)
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
