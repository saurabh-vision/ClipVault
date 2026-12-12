package com.clipvault.app.features.templates

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.folders.FolderWithCount

/**
 * Bottom sheet editor for creating and modifying text templates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateEditorSheet(
    template: Template?,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String, isFavorite: Boolean, folderId: Long?) -> Unit,
    modifier: Modifier = Modifier,
    folders: List<FolderWithCount> = emptyList(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(template) { mutableStateOf(template?.title.orEmpty()) }
    var bodyValue by remember(template) {
        mutableStateOf(TextFieldValue(template?.body.orEmpty()))
    }
    var isFavorite by remember(template) { mutableStateOf(template?.isFavorite ?: false) }
    var selectedFolderId by remember(template) { mutableStateOf(template?.folderId) }
    var showCustomVarDialog by remember { mutableStateOf(false) }

    val parsed by remember(bodyValue.text) {
        derivedStateOf { TemplateEngine.parse(bodyValue.text) }
    }

    val canSave by remember(title, parsed, bodyValue.text) {
        derivedStateOf {
            title.isNotBlank() &&
                title.length <= TemplateEngine.MAX_TITLE_LENGTH &&
                parsed.isValid &&
                bodyValue.text.isNotBlank()
        }
    }

    fun insertSyntax(snippet: String) {
        val currentText = bodyValue.text
        val selection = bodyValue.selection
        val newText = buildString {
            append(currentText.substring(0, selection.min))
            append(snippet)
            append(currentText.substring(selection.max))
        }
        val newCursor = selection.min + snippet.length
        bodyValue = TextFieldValue(
            text = newText,
            selection = TextRange(newCursor),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        if (template != null) R.string.template_editor_edit_title else R.string.template_editor_new_title,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClick = { isFavorite = !isFavorite }) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(R.string.action_favorite),
                        tint = if (isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= TemplateEngine.MAX_TITLE_LENGTH) title = it },
                label = { Text(stringResource(R.string.template_editor_title_label)) },
                supportingText = {
                    val msg = if (title.isBlank()) {
                        stringResource(R.string.template_error_empty_title)
                    } else {
                        "${title.length} / ${TemplateEngine.MAX_TITLE_LENGTH}"
                    }
                    Text(msg)
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (folders.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.template_editor_folder_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedFolderId == null,
                        onClick = { selectedFolderId = null },
                        label = { Text(stringResource(R.string.folders_no_folder)) },
                    )
                    folders.forEach { item ->
                        FilterChip(
                            selected = selectedFolderId == item.folder.id,
                            onClick = { selectedFolderId = item.folder.id },
                            label = { Text(item.folder.name) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.template_editor_insert_variable),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { showCustomVarDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.template_editor_custom_var_button))
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "{Name}",
                    "{Option:A|B}",
                    "{Date}",
                    "{Time}",
                    "{Day}",
                    "{Month}",
                    "{Year}",
                    "{Clipboard}",
                ).forEach { chipSyntax ->
                    AssistChip(
                        onClick = { insertSyntax(chipSyntax) },
                        label = { Text(chipSyntax) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = bodyValue,
                onValueChange = { if (it.text.length <= TemplateEngine.MAX_BODY_LENGTH) bodyValue = it },
                label = { Text(stringResource(R.string.template_editor_body_label)) },
                supportingText = {
                    val msg = if (bodyValue.text.isBlank()) {
                        stringResource(R.string.template_error_empty_body)
                    } else {
                        "${bodyValue.text.length} / ${TemplateEngine.MAX_BODY_LENGTH}"
                    }
                    Text(msg)
                },
                minLines = 5,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
            )

            if (parsed.errors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                for (error in parsed.errors) {
                    Text(
                        text = "• ${error.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (bodyValue.text.isNotBlank() && parsed.variables.isEmpty() && parsed.builtIns.isEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.template_editor_no_variables_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (parsed.isValid && bodyValue.text.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.template_editor_preview_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val sampleValues = remember(parsed) {
                        parsed.variables.associate { v ->
                            v.name to when (v) {
                                is TextVariable -> v.defaultValue ?: "[${v.name}]"
                                is ChoiceVariable -> v.defaultOption
                            }
                        }
                    }
                    val previewResult = remember(parsed, sampleValues) {
                        TemplateEngine.render(parsed, sampleValues)
                    }
                    val highlightColor = MaterialTheme.colorScheme.primary
                    val annotatedPreview = remember(previewResult.text, sampleValues, highlightColor) {
                        buildAnnotatedString {
                            val text = previewResult.text
                            var idx = 0
                            val tokens = sampleValues.values.filter { it.isNotEmpty() }.distinct()
                            while (idx < text.length) {
                                val match = tokens
                                    .mapNotNull { tok ->
                                        val pos = text.indexOf(tok, idx)
                                        if (pos >= 0) pos to tok else null
                                    }
                                    .minByOrNull { it.first }
                                if (match == null) {
                                    append(text.substring(idx))
                                    break
                                }
                                if (match.first > idx) {
                                    append(text.substring(idx, match.first))
                                }
                                withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold)) {
                                    append(match.second)
                                }
                                idx = match.first + match.second.length
                            }
                        }
                    }
                    Text(
                        text = annotatedPreview,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = { onSave(title.trim(), bodyValue.text, isFavorite, selectedFolderId) },
                    enabled = canSave,
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }

    if (showCustomVarDialog) {
        InsertVariableDialog(
            onDismiss = { showCustomVarDialog = false },
            onInsert = { syntax ->
                insertSyntax(syntax)
                showCustomVarDialog = false
            },
        )
    }
}

@Composable
private fun InsertVariableDialog(
    onDismiss: () -> Unit,
    onInsert: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var defaultVal by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.template_editor_custom_var_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= TemplateEngine.MAX_VARIABLE_NAME_LENGTH) name = it },
                    label = { Text(stringResource(R.string.template_editor_var_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = defaultVal,
                    onValueChange = { defaultVal = it },
                    label = { Text(stringResource(R.string.template_editor_var_default_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isNotEmpty()) {
                        val cleanDefault = defaultVal.trim()
                        val syntax = if (cleanDefault.isNotEmpty()) {
                            "{$cleanName|$cleanDefault}"
                        } else {
                            "{$cleanName}"
                        }
                        onInsert(syntax)
                    }
                },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.template_editor_insert_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
