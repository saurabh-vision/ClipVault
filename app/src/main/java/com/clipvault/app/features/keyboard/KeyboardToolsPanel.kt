package com.clipvault.app.features.keyboard

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.tools.TextTool
import com.clipvault.app.features.tools.ToolResult
import com.clipvault.app.features.tools.formatToolError
import com.clipvault.app.features.tools.toolLabelRes

/**
 * Keyboard panel content for the Tools tab.
 * Offers 5 recent non-sensitive active clips, 8 quick offline transforms, a 2-line preview,
 * and an explicit Paste button disabled above 10,000 characters. Never reads editor text.
 */
@Composable
fun KeyboardToolsContent(
    uiState: KeyboardUiState,
    onToolsClipSelected: (Long) -> Unit,
    onQuickToolSelected: (TextTool) -> Unit,
    onPasteToolsResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        uiState.isStorageUnavailable -> {
            StorageUnavailableState(modifier = modifier.fillMaxSize())
        }
        uiState.inputContext.isPasswordField -> {
            PasswordFieldHiddenState(modifier = modifier.fillMaxSize())
        }
        uiState.isExcludedAppHidden -> {
            ExcludedAppHiddenState(modifier = modifier.fillMaxSize())
        }
        uiState.toolsClips.isEmpty() -> {
            EmptyToolsState(modifier = modifier.fillMaxSize())
        }
        else -> {
            ToolsActiveContent(
                uiState = uiState,
                onToolsClipSelected = onToolsClipSelected,
                onQuickToolSelected = onQuickToolSelected,
                onPasteToolsResult = onPasteToolsResult,
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun StorageUnavailableState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.keyboard_storage_unavailable_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyToolsState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Build,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.keyboard_tools_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToolsActiveContent(
    uiState: KeyboardUiState,
    onToolsClipSelected: (Long) -> Unit,
    onQuickToolSelected: (TextTool) -> Unit,
    onPasteToolsResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val result = uiState.toolsResult
    val canPaste = result is ToolResult.Success &&
        result.output.isNotEmpty() &&
        !uiState.toolsPreviewTooLong

    Column(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            uiState.toolsClips.forEach { clip ->
                FilterChip(
                    selected = uiState.selectedToolsClipId == clip.id,
                    onClick = { onToolsClipSelected(clip.id) },
                    label = {
                        Text(
                            text = clip.preview(maxChars = 22),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TextTool.KEYBOARD_QUICK_TOOLS.forEach { tool ->
                FilterChip(
                    selected = uiState.selectedQuickTool == tool,
                    onClick = { onQuickToolSelected(tool) },
                    label = {
                        Text(
                            text = stringResource(toolLabelRes(tool)),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                val previewText = when {
                    uiState.toolsPreviewTooLong -> stringResource(R.string.keyboard_tools_paste_too_long)
                    result is ToolResult.Failure -> formatToolError(context, result)
                    result is ToolResult.Success -> result.output
                    else -> ""
                }
                val textColor = if (uiState.toolsPreviewTooLong || result is ToolResult.Failure) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Text(
                    text = previewText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = textColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }

            Button(
                onClick = onPasteToolsResult,
                enabled = canPaste,
            ) {
                Text(stringResource(R.string.keyboard_tools_paste))
            }
        }
    }
}
