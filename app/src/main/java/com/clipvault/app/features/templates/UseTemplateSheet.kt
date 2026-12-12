package com.clipvault.app.features.templates

import android.content.Intent
import com.clipvault.app.core.util.launchSafely
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R

/**
 * Bottom sheet allowing user to fill variables and copy, share, or save as a clip.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UseTemplateSheet(
    template: Template,
    onDismiss: () -> Unit,
    onCopy: (renderedText: String) -> Unit,
    modifier: Modifier = Modifier,
    savedValues: Map<String, String> = emptyMap(),
    latestClipText: String? = null,
    onSaveValues: (Map<String, String>) -> Unit = {},
    onSaveAsClip: ((renderedText: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val parsed = remember(template.body) {
        TemplateEngine.parse(template.body)
    }

    val values = remember(template, savedValues) {
        mutableStateMapOf<String, String>().apply {
            for (v in parsed.variables) {
                val remembered = savedValues[v.name]
                when (v) {
                    is TextVariable -> {
                        val initial = remembered?.takeIf { it.isNotBlank() } ?: v.defaultValue
                        if (initial != null) put(v.name, initial)
                    }
                    is ChoiceVariable -> {
                        val initial = remembered?.takeIf { it in v.options } ?: v.defaultOption
                        put(v.name, initial)
                    }
                }
            }
        }
    }

    val renderContext = remember(latestClipText) {
        RenderContext(getClipboardText = { latestClipText })
    }

    val renderedResult by remember(parsed, values.toMap(), renderContext) {
        derivedStateOf {
            TemplateEngine.render(parsed, values.toMap(), renderContext)
        }
    }

    val textVariables = remember(parsed.variables) {
        parsed.variables.filterIsInstance<TextVariable>()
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
            Text(
                text = template.title,
                style = MaterialTheme.typography.titleLarge,
            )

            Spacer(modifier = Modifier.height(16.dp))

            for (variable in parsed.variables) {
                when (variable) {
                    is TextVariable -> {
                        val isLastText = variable.name == textVariables.lastOrNull()?.name
                        OutlinedTextField(
                            value = values[variable.name].orEmpty(),
                            onValueChange = { values[variable.name] = it },
                            label = { Text(variable.name) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                imeAction = if (isLastText) ImeAction.Done else ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                onDone = { focusManager.clearFocus() },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        )
                    }

                    is ChoiceVariable -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                        ) {
                            Text(
                                text = variable.name,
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
                                for (opt in variable.options) {
                                    val isSelected = (values[variable.name] ?: variable.defaultOption) == opt
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { values[variable.name] = opt },
                                        label = { Text(opt) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.template_use_preview_label),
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
                Text(
                    text = renderedResult.text.ifBlank { stringResource(R.string.template_empty_output) },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, renderedResult.text)
                        }
                        context.launchSafely(
                            Intent.createChooser(shareIntent, context.getString(R.string.template_share_chooser)),
                        )
                    },
                ) {
                    Icon(imageVector = Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_share))
                }

                if (onSaveAsClip != null) {
                    OutlinedButton(
                        onClick = {
                            onSaveValues(values.toMap())
                            onSaveAsClip(renderedResult.text)
                            onDismiss()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.template_action_save_as_clip))
                    }
                }

                Button(
                    onClick = {
                        onSaveValues(values.toMap())
                        onCopy(renderedResult.text)
                        onDismiss()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_copy))
                }
            }
        }
    }
}
