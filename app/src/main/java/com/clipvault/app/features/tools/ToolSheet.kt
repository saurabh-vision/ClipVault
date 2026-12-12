package com.clipvault.app.features.tools

import android.content.Context
import androidx.annotation.StringRes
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.theme.ClipVaultTheme

/**
 * Reusable ModalBottomSheet allowing users to run any offline text tool on a copy of a clip
 * without altering the original clip. Supports in-memory chaining ("Use result as input").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolSheet(
    initialText: String,
    toolsEngine: ToolsEngine,
    onCopyResult: (String) -> Unit,
    onShareResult: (String) -> Unit,
    onSaveAsNewClip: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var workingInput by remember(initialText) { mutableStateOf(initialText) }
    var selectedTool by remember { mutableStateOf<TextTool?>(null) }
    var caseSensitiveDedupe by remember { mutableStateOf(true) }
    var stats by remember(initialText) { mutableStateOf(toolsEngine.computeStats(initialText)) }
    var toolResult by remember { mutableStateOf<ToolResult?>(null) }
    var isProcessing by remember { mutableStateOf(false) }

    LaunchedEffect(workingInput, selectedTool, caseSensitiveDedupe) {
        isProcessing = true
        stats = toolsEngine.computeStatsOffMain(workingInput)
        toolResult = selectedTool?.let { tool ->
            toolsEngine.applyOffMain(
                tool = tool,
                input = workingInput,
                options = ToolOptions(caseSensitiveLineDedupe = caseSensitiveDedupe),
            )
        }
        isProcessing = false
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
                text = stringResource(R.string.title_text_tools),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )

            ToolRunnerContent(
                inputText = workingInput,
                selectedTool = selectedTool,
                caseSensitiveDedupe = caseSensitiveDedupe,
                stats = stats,
                result = toolResult,
                isProcessing = isProcessing,
                onSelectTool = { selectedTool = it },
                onToggleCaseSensitiveDedupe = { caseSensitiveDedupe = it },
                onUseResultAsInput = {
                    val success = toolResult as? ToolResult.Success ?: return@ToolRunnerContent
                    if (!success.isValidationOnly) {
                        workingInput = success.output
                        selectedTool = null
                        toolResult = null
                    }
                },
                onCopyResult = {
                    val success = toolResult as? ToolResult.Success ?: return@ToolRunnerContent
                    onCopyResult(success.output)
                },
                onShareResult = {
                    val success = toolResult as? ToolResult.Success ?: return@ToolRunnerContent
                    onShareResult(success.output)
                },
                onSaveAsNewClip = {
                    val success = toolResult as? ToolResult.Success ?: return@ToolRunnerContent
                    onSaveAsNewClip(success.output)
                    onDismiss()
                },
                showBeforePreview = true,
            )
        }
    }
}

/**
 * Shared composable presenting categorized offline tools, live [TextStats],
 * capped Before/After previews, in-memory chaining, and explicit Copy/Share/Save actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongParameterList")
@Composable
fun ToolRunnerContent(
    inputText: String,
    selectedTool: TextTool?,
    caseSensitiveDedupe: Boolean,
    stats: TextStats,
    result: ToolResult?,
    isProcessing: Boolean,
    onSelectTool: (TextTool) -> Unit,
    onToggleCaseSensitiveDedupe: (Boolean) -> Unit,
    onUseResultAsInput: () -> Unit,
    onCopyResult: () -> Unit,
    onShareResult: () -> Unit,
    onSaveAsNewClip: () -> Unit,
    showBeforePreview: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var selectedCategory by remember(selectedTool) {
        mutableStateOf(selectedTool?.category ?: ToolCategory.CASE)
    }
    var showFullPreview by remember(inputText, selectedTool, result) { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextStatsStrip(stats = stats)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolCategory.entries.forEach { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                    label = { Text(stringResource(categoryLabelRes(category))) },
                )
            }
        }

        val categoryTools = remember(selectedCategory) {
            TextTool.entries.filter { it.category == selectedCategory }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            categoryTools.forEach { tool ->
                FilterChip(
                    selected = selectedTool == tool,
                    onClick = { onSelectTool(tool) },
                    label = { Text(stringResource(toolLabelRes(tool))) },
                )
            }
        }

        if (selectedTool == TextTool.REMOVE_DUPLICATE_LINES) {
            FilterChip(
                selected = caseSensitiveDedupe,
                onClick = { onToggleCaseSensitiveDedupe(!caseSensitiveDedupe) },
                label = { Text(stringResource(R.string.tool_case_sensitive_dedupe)) },
            )
        }

        if (selectedTool == TextTool.URL_DECODE) {
            Text(
                text = stringResource(R.string.tools_url_decode_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (isProcessing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        ResultPreviewSection(
            context = context,
            inputText = inputText,
            selectedTool = selectedTool,
            result = result,
            showBeforePreview = showBeforePreview,
            showFullPreview = showFullPreview,
            onToggleShowFull = { showFullPreview = !showFullPreview },
        )

        ActionButtonsBar(
            inputText = inputText,
            result = result,
            onUseResultAsInput = onUseResultAsInput,
            onCopyResult = onCopyResult,
            onShareResult = onShareResult,
            onSaveAsNewClip = onSaveAsNewClip,
        )
    }
}

@Composable
private fun TextStatsStrip(stats: TextStats) {
    val readLabel = if (stats.readingTimeSeconds < 60) {
        stringResource(R.string.tools_reading_seconds, stats.readingTimeSeconds)
    } else {
        stringResource(R.string.tools_reading_minutes, (stats.readingTimeSeconds + 30) / 60)
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(
                R.string.tools_stats_summary,
                stats.characters,
                stats.codePoints,
                stats.words,
                stats.lines,
                stats.utf8Bytes,
                readLabel,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun ResultPreviewSection(
    context: Context,
    inputText: String,
    selectedTool: TextTool?,
    result: ToolResult?,
    showBeforePreview: Boolean,
    showFullPreview: Boolean,
    onToggleShowFull: () -> Unit,
) {
    if (showBeforePreview) {
        PreviewCard(
            label = stringResource(R.string.tools_before_label),
            text = inputText,
            showFull = showFullPreview,
            onToggleShowFull = onToggleShowFull,
        )
    }

    when {
        selectedTool == null && result == null -> {
            Text(
                text = stringResource(R.string.tools_select_prompt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        result is ToolResult.Failure -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = formatToolError(context, result),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        result is ToolResult.Success && result.isValidationOnly -> {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.tools_valid_json),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
        result is ToolResult.Success -> {
            PreviewCard(
                label = stringResource(R.string.tools_after_label),
                text = result.output,
                showFull = showFullPreview,
                onToggleShowFull = onToggleShowFull,
            )
        }
    }
}

@Composable
private fun PreviewCard(
    label: String,
    text: String,
    showFull: Boolean,
    onToggleShowFull: () -> Unit,
) {
    val isTruncated = text.length > ToolsConstants.PREVIEW_DIFF_LIMIT
    val displayed = if (isTruncated && !showFull) {
        text.take(ToolsConstants.PREVIEW_DIFF_LIMIT) + "…"
    } else {
        text
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (isTruncated) {
                    TextButton(onClick = onToggleShowFull) {
                        Text(
                            if (showFull) {
                                stringResource(R.string.tools_show_less)
                            } else {
                                stringResource(R.string.tools_show_full, text.length)
                            },
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = displayed,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionButtonsBar(
    inputText: String,
    result: ToolResult?,
    onUseResultAsInput: () -> Unit,
    onCopyResult: () -> Unit,
    onShareResult: () -> Unit,
    onSaveAsNewClip: () -> Unit,
) {
    val success = result as? ToolResult.Success
    val canCopyOrShare = success != null && !success.isValidationOnly && success.output.isNotEmpty()
    val canSaveNew = canCopyOrShare && success.output != inputText

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedButton(
            onClick = onUseResultAsInput,
            enabled = canCopyOrShare,
        ) {
            Icon(
                imageVector = Icons.Default.SwapVert,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(stringResource(R.string.tools_use_result_as_input))
        }

        Button(
            onClick = onCopyResult,
            enabled = canCopyOrShare,
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(stringResource(R.string.action_copy))
        }

        OutlinedButton(
            onClick = onShareResult,
            enabled = canCopyOrShare,
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(stringResource(R.string.action_share))
        }

        OutlinedButton(
            onClick = onSaveAsNewClip,
            enabled = canSaveNew,
        ) {
            Icon(
                imageVector = Icons.Default.BookmarkAdd,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(stringResource(R.string.tools_save_as_new_clip))
        }
    }
    Spacer(modifier = Modifier.height(4.dp))
}

@StringRes
fun categoryLabelRes(category: ToolCategory): Int = when (category) {
    ToolCategory.CASE -> R.string.tools_cat_case
    ToolCategory.CLEANUP -> R.string.tools_cat_cleanup
    ToolCategory.LINES -> R.string.tools_cat_lines
    ToolCategory.LINKS -> R.string.tools_cat_links
    ToolCategory.ENCODE_DECODE -> R.string.tools_cat_encode_decode
    ToolCategory.JSON -> R.string.tools_cat_json
    ToolCategory.EXTRACT -> R.string.tools_cat_extract
}

private val TOOL_LABEL_MAP: Map<TextTool, Int> = mapOf(
    TextTool.UPPERCASE to R.string.tool_uppercase,
    TextTool.LOWERCASE to R.string.tool_lowercase,
    TextTool.TITLE_CASE to R.string.tool_title_case,
    TextTool.SENTENCE_CASE to R.string.tool_sentence_case,
    TextTool.TRIM to R.string.tool_trim,
    TextTool.COLLAPSE_WHITESPACE to R.string.tool_collapse_whitespace,
    TextTool.REMOVE_LINE_BREAKS to R.string.tool_remove_line_breaks,
    TextTool.REMOVE_BLANK_LINES to R.string.tool_remove_blank_lines,
    TextTool.STRAIGHTEN_QUOTES to R.string.tool_straighten_quotes,
    TextTool.STRIP_INVISIBLE_CHARS to R.string.tool_strip_invisible_chars,
    TextTool.SORT_LINES_ASC to R.string.tool_sort_lines_asc,
    TextTool.SORT_LINES_DESC to R.string.tool_sort_lines_desc,
    TextTool.REMOVE_DUPLICATE_LINES to R.string.tool_remove_duplicate_lines,
    TextTool.REVERSE_LINES to R.string.tool_reverse_lines,
    TextTool.STRIP_TRACKING_PARAMS to R.string.tool_strip_tracking_params,
    TextTool.BASE64_ENCODE to R.string.tool_base64_encode,
    TextTool.BASE64_URL_ENCODE to R.string.tool_base64_url_encode,
    TextTool.BASE64_DECODE to R.string.tool_base64_decode,
    TextTool.URL_ENCODE to R.string.tool_url_encode,
    TextTool.URL_DECODE to R.string.tool_url_decode,
    TextTool.JSON_PRETTY to R.string.tool_json_pretty,
    TextTool.JSON_MINIFY to R.string.tool_json_minify,
    TextTool.JSON_VALIDATE to R.string.tool_json_validate,
    TextTool.EXTRACT_EMAILS to R.string.tool_extract_emails,
    TextTool.EXTRACT_URLS to R.string.tool_extract_urls,
    TextTool.EXTRACT_NUMBERS to R.string.tool_extract_numbers,
)

@StringRes
fun toolLabelRes(tool: TextTool): Int =
    TOOL_LABEL_MAP[tool] ?: R.string.title_text_tools

fun formatToolError(context: Context, failure: ToolResult.Failure): String = when (failure.error) {
    ToolError.EMPTY_INPUT -> context.getString(R.string.tool_error_empty_input)
    ToolError.TOO_LARGE -> context.getString(R.string.tool_error_too_large)
    ToolError.OUTPUT_TOO_LARGE -> context.getString(R.string.tool_error_output_too_large)
    ToolError.INVALID_BASE64 -> context.getString(R.string.tool_error_invalid_base64)
    ToolError.INVALID_UTF8 -> context.getString(R.string.tool_error_invalid_utf8)
    ToolError.INVALID_URL_ENCODING -> context.getString(R.string.tool_error_invalid_url_encoding)
    ToolError.INVALID_JSON -> if (failure.line != null && failure.column != null) {
        context.getString(R.string.tool_error_invalid_json_loc, failure.line, failure.column)
    } else {
        context.getString(R.string.tool_error_invalid_json)
    }
    ToolError.TOO_DEEP -> context.getString(R.string.tool_error_too_deep)
    ToolError.NOTHING_FOUND -> context.getString(R.string.tool_error_nothing_found)
}
