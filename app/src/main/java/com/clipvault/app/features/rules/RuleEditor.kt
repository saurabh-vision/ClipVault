package com.clipvault.app.features.rules

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.SensitivityHint
import com.clipvault.app.features.folders.Folder
import java.util.UUID

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleEditorDialog(
    initialRule: ClipRule?,
    clipsFolders: List<Folder>,
    onSave: (ClipRule) -> Unit,
    onDismiss: () -> Unit,
) {
    val isNew = initialRule == null
    var name by remember(initialRule) { mutableStateOf(initialRule?.name ?: "") }
    var enabled by remember(initialRule) { mutableStateOf(initialRule?.enabled ?: true) }
    var conditions by remember(initialRule) {
        mutableStateOf(
            initialRule?.conditions ?: listOf(RuleCondition.TypeIs(setOf(ClipType.URL))),
        )
    }
    var dontSave by remember(initialRule) {
        mutableStateOf(initialRule?.actions?.any { it is RuleAction.DontSave } ?: false)
    }
    val initialExpire = initialRule?.actions?.filterIsInstance<RuleAction.ExpireAfter>()?.firstOrNull()
    var expireEnabled by remember(initialRule) { mutableStateOf(initialExpire != null) }
    var expireDurationMillis by remember(initialRule) {
        mutableStateOf(initialExpire?.durationMillis ?: HOUR_MS)
    }
    var customMinutesText by remember(initialRule) {
        mutableStateOf(((initialExpire?.durationMillis ?: HOUR_MS) / MINUTE_MS).toString())
    }
    var markSensitive by remember(initialRule) {
        mutableStateOf(initialRule?.actions?.any { it is RuleAction.MarkSensitive } ?: false)
    }
    val initialFolder = initialRule?.actions?.filterIsInstance<RuleAction.MoveToFolder>()?.firstOrNull()
    var moveToFolderEnabled by remember(initialRule) { mutableStateOf(initialFolder != null) }
    var selectedFolderId by remember(initialRule) { mutableStateOf(initialFolder?.folderId) }
    var attemptedSave by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showAddConditionMenu by remember { mutableStateOf(false) }

    val draftActions = remember(
        dontSave,
        expireEnabled,
        expireDurationMillis,
        markSensitive,
        moveToFolderEnabled,
        selectedFolderId,
    ) {
        buildList {
            if (dontSave) add(RuleAction.DontSave)
            if (expireEnabled) add(RuleAction.ExpireAfter(expireDurationMillis))
            if (markSensitive) add(RuleAction.MarkSensitive)
            val fid = selectedFolderId
            if (moveToFolderEnabled && fid != null) add(RuleAction.MoveToFolder(fid))
        }
    }

    val draftRule = remember(initialRule, name, enabled, conditions, draftActions) {
        ClipRule(
            id = initialRule?.id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            enabled = enabled,
            conditions = conditions,
            actions = draftActions,
        )
    }

    val isDirty = remember(initialRule, name, enabled, conditions, draftActions) {
        if (initialRule == null) {
            name.isNotBlank() || draftActions.isNotEmpty() || conditions.size != 1
        } else {
            name.trim() != initialRule.name ||
                enabled != initialRule.enabled ||
                conditions != initialRule.conditions ||
                draftActions != initialRule.actions
        }
    }

    val validationErrors = remember(draftRule) { RuleValidation.validateRule(draftRule) }
    val requestClose = {
        if (isDirty) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }

    BackHandler(onBack = requestClose)

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (isNew) {
                                stringResource(R.string.rules_editor_new_title)
                            } else {
                                stringResource(R.string.rules_editor_edit_title)
                            },
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = requestClose) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                            )
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                attemptedSave = true
                                if (validationErrors.isEmpty()) {
                                    onSave(draftRule)
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.action_save),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= RuleValidation.MAX_NAME_LENGTH + 5) name = it },
                    label = { Text(stringResource(R.string.rules_editor_name_label)) },
                    singleLine = true,
                    isError = attemptedSave && nameError(validationErrors) != null,
                    supportingText = {
                        val err = nameError(validationErrors)
                        Text(
                            text = if (attemptedSave && err != null) {
                                formatValidationError(err)
                            } else {
                                "${name.trim().length}/${RuleValidation.MAX_NAME_LENGTH}"
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.rules_editor_enabled_label),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.rules_editor_conditions_header),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedButton(
                        onClick = { showAddConditionMenu = true },
                        enabled = conditions.size < RuleValidation.MAX_CONDITIONS_PER_RULE,
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.rules_editor_add_condition))
                    }
                    DropdownMenu(
                        expanded = showAddConditionMenu,
                        onDismissRequest = { showAddConditionMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_condition_type)) },
                            onClick = {
                                conditions = conditions + RuleCondition.TypeIs(setOf(ClipType.URL))
                                showAddConditionMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_condition_sensitivity)) },
                            onClick = {
                                conditions = conditions + RuleCondition.SensitivityIs(
                                    setOf(SensitivityHint.POSSIBLE_CARD),
                                )
                                showAddConditionMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_condition_contains)) },
                            onClick = {
                                conditions = conditions + RuleCondition.Contains("", ignoreCase = true)
                                showAddConditionMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_condition_starts_with)) },
                            onClick = {
                                conditions = conditions + RuleCondition.StartsWith("", ignoreCase = true)
                                showAddConditionMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_condition_length_min)) },
                            onClick = {
                                conditions = conditions + RuleCondition.LengthAtLeast(20)
                                showAddConditionMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rules_condition_length_max)) },
                            onClick = {
                                conditions = conditions + RuleCondition.LengthAtMost(100)
                                showAddConditionMenu = false
                            },
                        )
                    }
                }

                if (attemptedSave && conditions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.rules_error_no_conditions),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                conditions.forEachIndexed { index, condition ->
                    ConditionCard(
                        condition = condition,
                        showErrors = attemptedSave,
                        onUpdate = { updated ->
                            conditions = conditions.toMutableList().also { it[index] = updated }
                        },
                        onRemove = {
                            conditions = conditions.toMutableList().also { it.removeAt(index) }
                        },
                    )
                }

                HorizontalDivider()

                Text(
                    text = stringResource(R.string.rules_editor_actions_header),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )

                if (attemptedSave && RuleValidationError.NoActions in validationErrors) {
                    Text(
                        text = stringResource(R.string.rules_error_no_actions),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                ActionCheckboxRow(
                    title = stringResource(R.string.rules_action_dont_save),
                    subtitle = stringResource(R.string.rules_action_dont_save_note),
                    checked = dontSave,
                    onCheckedChange = { dontSave = it },
                )

                ActionCheckboxRow(
                    title = stringResource(R.string.rules_action_mark_sensitive),
                    subtitle = null,
                    checked = markSensitive,
                    onCheckedChange = { markSensitive = it },
                )

                ActionCheckboxRow(
                    title = stringResource(R.string.rules_action_expire_after),
                    subtitle = null,
                    checked = expireEnabled,
                    onCheckedChange = { expireEnabled = it },
                )
                if (expireEnabled) {
                    ExpireDurationPicker(
                        selectedDurationMillis = expireDurationMillis,
                        customMinutesText = customMinutesText,
                        onSelectDuration = { ms ->
                            expireDurationMillis = ms
                            customMinutesText = (ms / MINUTE_MS).toString()
                        },
                        onCustomMinutesChange = { text ->
                            customMinutesText = text
                            val mins = text.toLongOrNull()
                            if (mins != null) {
                                expireDurationMillis = mins * MINUTE_MS
                            }
                        },
                        showError = attemptedSave &&
                            validationErrors.any { it is RuleValidationError.InvalidExpireDuration },
                    )
                }

                ActionCheckboxRow(
                    title = stringResource(R.string.rules_action_move_folder),
                    subtitle = null,
                    checked = moveToFolderEnabled,
                    onCheckedChange = { checked ->
                        moveToFolderEnabled = checked
                        if (checked && selectedFolderId == null) {
                            selectedFolderId = clipsFolders.firstOrNull()?.id
                        }
                    },
                )
                if (moveToFolderEnabled) {
                    if (clipsFolders.isEmpty()) {
                        Text(
                            text = stringResource(R.string.rules_no_clips_folders),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            clipsFolders.forEach { folder ->
                                FilterChip(
                                    selected = selectedFolderId == folder.id,
                                    onClick = { selectedFolderId = folder.id },
                                    label = { Text(folder.name) },
                                )
                            }
                        }
                        val validIds = clipsFolders.map { it.id }.toSet()
                        if (selectedFolderId != null && selectedFolderId !in validIds) {
                            Text(
                                text = stringResource(R.string.rules_folder_missing_badge),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.rules_discard_title)) },
            text = { Text(stringResource(R.string.rules_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        onDismiss()
                    },
                ) {
                    Text(stringResource(R.string.rules_discard_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConditionCard(
    condition: RuleCondition,
    showErrors: Boolean,
    onUpdate: (RuleCondition) -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when (condition) {
                        is RuleCondition.TypeIs -> stringResource(R.string.rules_condition_type)
                        is RuleCondition.SensitivityIs -> stringResource(R.string.rules_condition_sensitivity)
                        is RuleCondition.Contains -> stringResource(R.string.rules_condition_contains)
                        is RuleCondition.StartsWith -> stringResource(R.string.rules_condition_starts_with)
                        is RuleCondition.LengthAtLeast -> stringResource(R.string.rules_condition_length_min)
                        is RuleCondition.LengthAtMost -> stringResource(R.string.rules_condition_length_max)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.rules_editor_remove_condition),
                    )
                }
            }

            when (condition) {
                is RuleCondition.TypeIs -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ClipType.entries.forEach { clipType ->
                            val selected = clipType in condition.types
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val next = if (selected) {
                                        condition.types - clipType
                                    } else {
                                        condition.types + clipType
                                    }
                                    onUpdate(condition.copy(types = next))
                                },
                                label = { Text(clipType.name) },
                            )
                        }
                    }
                    if (showErrors && condition.types.isEmpty()) {
                        Text(
                            text = stringResource(R.string.rules_error_empty_types),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                is RuleCondition.SensitivityIs -> {
                    val hints = SensitivityHint.entries.filter { it != SensitivityHint.NONE }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        hints.forEach { hint ->
                            val selected = hint in condition.hints
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val next = if (selected) {
                                        condition.hints - hint
                                    } else {
                                        condition.hints + hint
                                    }
                                    onUpdate(condition.copy(hints = next))
                                },
                                label = { Text(RuleFormatter.formatHint(hint)) },
                            )
                        }
                    }
                    if (showErrors && condition.hints.isEmpty()) {
                        Text(
                            text = stringResource(R.string.rules_error_empty_sensitivity),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                is RuleCondition.Contains -> {
                    LiteralTextConditionEditor(
                        text = condition.text,
                        ignoreCase = condition.ignoreCase,
                        showError = showErrors &&
                            (condition.text.isEmpty() || condition.text.length > RuleValidation.MAX_TEXT_LENGTH),
                        onTextChange = { onUpdate(condition.copy(text = it)) },
                        onIgnoreCaseChange = { onUpdate(condition.copy(ignoreCase = it)) },
                    )
                }
                is RuleCondition.StartsWith -> {
                    LiteralTextConditionEditor(
                        text = condition.text,
                        ignoreCase = condition.ignoreCase,
                        showError = showErrors &&
                            (condition.text.isEmpty() || condition.text.length > RuleValidation.MAX_TEXT_LENGTH),
                        onTextChange = { onUpdate(condition.copy(text = it)) },
                        onIgnoreCaseChange = { onUpdate(condition.copy(ignoreCase = it)) },
                    )
                }
                is RuleCondition.LengthAtLeast -> {
                    var raw by remember(condition) { mutableStateOf(condition.minLength.toString()) }
                    OutlinedTextField(
                        value = raw,
                        onValueChange = { input ->
                            raw = input.filter { it.isDigit() }
                            onUpdate(condition.copy(minLength = raw.toIntOrNull() ?: 0))
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = showErrors &&
                            condition.minLength !in RuleValidation.MIN_LENGTH_BOUND..RuleValidation.MAX_LENGTH_BOUND,
                        label = { Text(stringResource(R.string.rules_length_bound_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is RuleCondition.LengthAtMost -> {
                    var raw by remember(condition) { mutableStateOf(condition.maxLength.toString()) }
                    OutlinedTextField(
                        value = raw,
                        onValueChange = { input ->
                            raw = input.filter { it.isDigit() }
                            onUpdate(condition.copy(maxLength = raw.toIntOrNull() ?: 0))
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = showErrors &&
                            condition.maxLength !in RuleValidation.MIN_LENGTH_BOUND..RuleValidation.MAX_LENGTH_BOUND,
                        label = { Text(stringResource(R.string.rules_length_bound_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LiteralTextConditionEditor(
    text: String,
    ignoreCase: Boolean,
    showError: Boolean,
    onTextChange: (String) -> Unit,
    onIgnoreCaseChange: (Boolean) -> Unit,
) {
    OutlinedTextField(
        value = text,
        onValueChange = { if (it.length <= RuleValidation.MAX_TEXT_LENGTH + 5) onTextChange(it) },
        singleLine = true,
        isError = showError,
        label = { Text(stringResource(R.string.rules_text_match_label)) },
        supportingText = {
            Text(
                if (showError) {
                    stringResource(R.string.rules_error_text_length)
                } else {
                    "${text.length}/${RuleValidation.MAX_TEXT_LENGTH}"
                },
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.rules_ignore_case), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = ignoreCase, onCheckedChange = onIgnoreCaseChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpireDurationPicker(
    selectedDurationMillis: Long,
    customMinutesText: String,
    onSelectDuration: (Long) -> Unit,
    onCustomMinutesChange: (String) -> Unit,
    showError: Boolean,
) {
    val presets = listOf(
        5 * MINUTE_MS to "5m",
        15 * MINUTE_MS to "15m",
        HOUR_MS to "1h",
        6 * HOUR_MS to "6h",
        DAY_MS to "1d",
        7 * DAY_MS to "7d",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { (millis, label) ->
                FilterChip(
                    selected = selectedDurationMillis == millis,
                    onClick = { onSelectDuration(millis) },
                    label = { Text(label) },
                )
            }
        }
        OutlinedTextField(
            value = customMinutesText,
            onValueChange = { onCustomMinutesChange(it.filter { ch -> ch.isDigit() }) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            isError = showError,
            label = { Text(stringResource(R.string.rules_custom_minutes_label)) },
            supportingText = if (showError) {
                { Text(stringResource(R.string.rules_error_expire_range)) }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ActionCheckboxRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun nameError(errors: List<RuleValidationError>): RuleValidationError? =
    errors.firstOrNull {
        it is RuleValidationError.BlankName ||
            it is RuleValidationError.NameTooLong ||
            it is RuleValidationError.ControlCharactersInName
    }

@Composable
private fun formatValidationError(error: RuleValidationError): String = when (error) {
    RuleValidationError.BlankName -> stringResource(R.string.rules_error_blank_name)
    is RuleValidationError.NameTooLong -> stringResource(R.string.rules_error_name_too_long)
    RuleValidationError.ControlCharactersInName -> stringResource(R.string.rules_error_control_chars)
    else -> stringResource(R.string.rules_error_generic)
}

