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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/**
 * Bottom sheet editor for creating and modifying text templates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateEditorSheet(
    template: Template?,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String, isFavorite: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(template) { mutableStateOf(template?.title.orEmpty()) }
    var bodyValue by remember(template) {
        mutableStateOf(TextFieldValue(template?.body.orEmpty()))
    }
    var isFavorite by remember(template) { mutableStateOf(template?.isFavorite ?: false) }

    val parsed by remember(bodyValue.text) {
        derivedStateOf { TemplateEngine.parse(bodyValue.text) }
    }

    val canSave by remember(title, parsed) {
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
                    text = if (template != null) "Edit Template" else "New Template",
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClick = { isFavorite = !isFavorite }) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= TemplateEngine.MAX_TITLE_LENGTH) title = it },
                label = { Text("Title") },
                supportingText = {
                    Text("${title.length} / ${TemplateEngine.MAX_TITLE_LENGTH}")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Variable Insertion Chips
            Text(
                text = "Insert variable or tag",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(onClick = { insertSyntax("{Name}") }, label = { Text("{Name}") })
                AssistChip(onClick = { insertSyntax("{Option:A|B}") }, label = { Text("{Choice}") })
                AssistChip(onClick = { insertSyntax("{Date}") }, label = { Text("{Date}") })
                AssistChip(onClick = { insertSyntax("{Time}") }, label = { Text("{Time}") })
                AssistChip(onClick = { insertSyntax("{Year}") }, label = { Text("{Year}") })
                AssistChip(onClick = { insertSyntax("{Clipboard}") }, label = { Text("{Clipboard}") })
                AssistChip(onClick = { insertSyntax("{Cursor}") }, label = { Text("{Cursor}") })
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = bodyValue,
                onValueChange = { if (it.text.length <= TemplateEngine.MAX_BODY_LENGTH) bodyValue = it },
                label = { Text("Template Body") },
                supportingText = {
                    Text("${bodyValue.text.length} / ${TemplateEngine.MAX_BODY_LENGTH}")
                },
                minLines = 5,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
            )

            // Errors & Warnings display
            if (parsed.errors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                for (error in parsed.errors) {
                    Text(
                        text = "• ${error.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (parsed.warnings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                for (warning in parsed.warnings) {
                    Text(
                        text = "• ${warning.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            // Live preview
            if (parsed.isValid && bodyValue.text.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Preview",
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
                    val previewResult = remember(parsed) {
                        TemplateEngine.render(parsed)
                    }
                    Text(
                        text = previewResult.text.ifBlank { "(empty output)" },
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
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = { onSave(title.trim(), bodyValue.text, isFavorite) },
                    enabled = canSave,
                ) {
                    Text("Save")
                }
            }
        }
    }
}

