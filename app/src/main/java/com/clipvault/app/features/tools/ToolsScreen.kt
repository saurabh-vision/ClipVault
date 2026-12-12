package com.clipvault.app.features.tools

import android.content.Intent
import com.clipvault.app.core.util.launchSafely
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.theme.ClipVaultTheme

/**
 * Navigation route entry point for the standalone offline Text Tools screen.
 * Clears volatile ViewModel text buffers on disposal.
 */
@Composable
fun ToolsRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ToolsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.onClearSession()
        }
    }

    LaunchedEffect(uiState.transientMessage) {
        val msg = uiState.transientMessage ?: return@LaunchedEffect
        val text = when (msg) {
            ToolsTransientMessage.COPIED -> context.getString(R.string.msg_copied)
            ToolsTransientMessage.CLIPBOARD_EMPTY -> context.getString(R.string.tools_paste_empty)
            ToolsTransientMessage.SAVED_AS_CLIP -> context.getString(R.string.tools_saved_new_clip)
        }
        snackbarHostState.showSnackbar(text)
        viewModel.onTransientMessageShown()
    }

    ToolsScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBackClick = onBackClick,
        onInputChange = viewModel::onInputChange,
        onPasteClick = viewModel::onPasteFromClipboard,
        onClearClick = viewModel::onClearSession,
        onSelectTool = viewModel::onSelectTool,
        onToggleCaseSensitiveDedupe = viewModel::onToggleCaseSensitiveDedupe,
        onUseResultAsInput = viewModel::onUseResultAsInput,
        onCopyResult = viewModel::onCopyResult,
        onShareResult = {
            val output = (uiState.result as? ToolResult.Success)?.output ?: return@ToolsScreen
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, output)
            }
            context.launchSafely(Intent.createChooser(sendIntent, null))
        },
        onSaveAsNewClip = viewModel::onSaveResultAsNewClip,
        modifier = modifier,
    )
}

/**
 * Standalone RAM-only Text Tools screen reachable from Settings > Tools.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun ToolsScreen(
    uiState: ToolsUiState,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit,
    onInputChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onClearClick: () -> Unit,
    onSelectTool: (TextTool) -> Unit,
    onToggleCaseSensitiveDedupe: (Boolean) -> Unit,
    onUseResultAsInput: () -> Unit,
    onCopyResult: () -> Unit,
    onShareResult: () -> Unit,
    onSaveAsNewClip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ClipVaultTheme.spacing

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_text_tools)) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
                actions = {
                    if (uiState.inputText.isNotEmpty() || uiState.selectedTool != null) {
                        TextButton(onClick = onClearClick) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(stringResource(R.string.action_clear))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.tools_screen_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = uiState.inputText,
                onValueChange = onInputChange,
                label = { Text(stringResource(R.string.tools_input_label)) },
                placeholder = { Text(stringResource(R.string.tools_input_hint)) },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onPasteClick) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(stringResource(R.string.tools_paste))
                }
            }

            ToolRunnerContent(
                inputText = uiState.inputText,
                selectedTool = uiState.selectedTool,
                caseSensitiveDedupe = uiState.caseSensitiveDedupe,
                stats = uiState.stats,
                result = uiState.result,
                isProcessing = uiState.isProcessing,
                onSelectTool = onSelectTool,
                onToggleCaseSensitiveDedupe = onToggleCaseSensitiveDedupe,
                onUseResultAsInput = onUseResultAsInput,
                onCopyResult = onCopyResult,
                onShareResult = onShareResult,
                onSaveAsNewClip = onSaveAsNewClip,
                showBeforePreview = false,
            )
        }
    }
}
