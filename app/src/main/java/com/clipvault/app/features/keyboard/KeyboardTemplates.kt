package com.clipvault.app.features.keyboard

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.saurabhvision.clipvault.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clipvault.app.features.templates.ChoiceVariable
import com.clipvault.app.features.templates.Template
import com.clipvault.app.features.templates.TemplateEngine
import com.clipvault.app.features.templates.TextVariable

/**
 * Keyboard panel content for the Templates tab.
 */
@Composable
fun TemplatesTabContent(
    uiState: KeyboardUiState,
    onTemplateClick: (Template) -> Unit,
    onChoiceOptionSelected: (variableName: String, option: String) -> Unit,
    onPasteChoiceTemplate: () -> Unit,
    onCancelChoiceTemplate: () -> Unit,
    onOpenApp: () -> Unit,
    onTemplateFormPrev: () -> Unit = {},
    onTemplateFormChoiceSelected: (String) -> Unit = {},
    onTemplateFormNextOrInsert: () -> Unit = {},
    onTemplateFormCancel: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            uiState.inputContext.isPasswordField -> {
                PasswordDisabledState()
            }

            uiState.templateForm != null -> {
                InlineTemplateFormStrip(
                    formState = uiState.templateForm,
                    onPrev = onTemplateFormPrev,
                    onChoiceSelected = onTemplateFormChoiceSelected,
                    onNextOrInsert = onTemplateFormNextOrInsert,
                    onCancel = onTemplateFormCancel,
                )
            }

            uiState.selectedTemplateForChoice != null -> {
                InlineChoiceSelector(
                    template = uiState.selectedTemplateForChoice,
                    selectedChoices = uiState.selectedChoiceValues,
                    onOptionSelected = onChoiceOptionSelected,
                    onPaste = onPasteChoiceTemplate,
                    onCancel = onCancelChoiceTemplate,
                )
            }

            uiState.templates.isEmpty() -> {
                EmptyTemplatesState(onOpenApp = onOpenApp)
            }

            else -> {
                TemplatesHorizontalList(
                    templates = uiState.templates,
                    onTemplateClick = onTemplateClick,
                )
            }
        }
    }
}

/**
 * Compact inline mini-form shown in the keyboard while filling template variables
 * using ClipVault's own QWERTY keys.
 */
@Composable
fun InlineTemplateFormStrip(
    formState: InlineTemplateFormState,
    onPrev: () -> Unit,
    onChoiceSelected: (String) -> Unit,
    onNextOrInsert: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentVar = formState.currentVariable ?: return
    val currentValue = formState.values[currentVar.name].orEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    modifier = Modifier.size(18.dp),
                )
            }

            Text(
                text = "${currentVar.name} (${formState.currentIndex + 1}/${formState.variables.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (currentVar is TextVariable) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = if (currentValue.isEmpty()) stringResource(R.string.keyboard_templates_type_below) else "$currentValue|",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            if (formState.currentIndex > 0) {
                OutlinedButton(
                    onClick = onPrev,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text(stringResource(R.string.keyboard_templates_prev), style = MaterialTheme.typography.labelSmall)
                }
            }

            Button(
                onClick = onNextOrInsert,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text(
                    text = if (formState.isLastField) {
                        stringResource(R.string.keyboard_templates_insert)
                    } else {
                        stringResource(R.string.keyboard_templates_next)
                    },
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        if (currentVar is ChoiceVariable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (opt in currentVar.options) {
                    val selected = (currentValue.ifEmpty { currentVar.defaultOption }) == opt
                    FilterChip(
                        selected = selected,
                        onClick = { onChoiceSelected(opt) },
                        label = { Text(opt, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PasswordDisabledState() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(16.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Templates disabled in password fields",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyTemplatesState(onOpenApp: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(16.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.keyboard_templates_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onOpenApp) {
            Text(stringResource(R.string.keyboard_templates_open_app))
        }
    }
}

@Composable
private fun TemplatesHorizontalList(
    templates: List<Template>,
    onTemplateClick: (Template) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(
            items = templates,
            key = { it.id },
        ) { template ->
            KeyboardTemplateChip(
                template = template,
                onClick = { onTemplateClick(template) },
            )
        }
    }
}

@Composable
private fun KeyboardTemplateChip(
    template: Template,
    onClick: () -> Unit,
) {
    val parsed = remember(template.body) { TemplateEngine.parse(template.body) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (template.isFavorite) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            },
        ),
        modifier = Modifier
            .clickable(onClick = onClick)
            .height(52.dp),
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (template.isFavorite) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }

            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = template.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (parsed.hasTextVariables) {
                    Text(
                        text = "Needs input",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            if (parsed.hasTextVariables) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun InlineChoiceSelector(
    template: Template,
    selectedChoices: Map<String, String>,
    onOptionSelected: (variableName: String, option: String) -> Unit,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
) {
    val parsed = remember(template.body) { TemplateEngine.parse(template.body) }
    val choiceVariables = remember(parsed) {
        parsed.variables.filterIsInstance<ChoiceVariable>()
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(4.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = template.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            for (choiceVar in choiceVariables) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (opt in choiceVar.options) {
                        val isSelected = (selectedChoices[choiceVar.name] ?: choiceVar.defaultOption) == opt
                        FilterChip(
                            selected = isSelected,
                            onClick = { onOptionSelected(choiceVar.name, opt) },
                            label = { Text(opt, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(onClick = onPaste) {
                    Text(stringResource(R.string.keyboard_templates_paste))
                }
            }
        }
    }
}

