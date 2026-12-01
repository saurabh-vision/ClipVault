package com.clipvault.app.features.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.ClipRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One-shot transient UI notifications for [ToolsScreen].
 */
enum class ToolsTransientMessage {
    COPIED,
    CLIPBOARD_EMPTY,
    SAVED_AS_CLIP,
}

/**
 * Volatile RAM-only UI state for the standalone Text Tools screen.
 * Intentionally excluded from SavedStateHandle and persistent storage.
 */
data class ToolsUiState(
    val inputText: String = "",
    val selectedTool: TextTool? = null,
    val caseSensitiveDedupe: Boolean = true,
    val stats: TextStats = TextStats(0, 0, 0, 0, 0, 0),
    val result: ToolResult? = null,
    val isProcessing: Boolean = false,
    val transientMessage: ToolsTransientMessage? = null,
) {
    val canCopyOrShare: Boolean
        get() = result is ToolResult.Success && result.output.isNotEmpty() && !result.isValidationOnly

    val canSaveAsNewClip: Boolean
        get() = result is ToolResult.Success &&
            !result.isValidationOnly &&
            result.output.isNotEmpty() &&
            result.output != inputText

    val canUseResultAsInput: Boolean
        get() = result is ToolResult.Success &&
            !result.isValidationOnly &&
            result.output.isNotEmpty()
}

/**
 * ViewModel for standalone offline Text Tools. Holds text strictly in RAM without SavedStateHandle,
 * Disk persistence, or automatic clipboard reads.
 */
@HiltViewModel
class ToolsViewModel @Inject constructor(
    private val toolsEngine: ToolsEngine,
    private val clipboardHelper: ClipboardHelper,
    private val clipRepository: ClipRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ToolsUiState())
    val uiState: StateFlow<ToolsUiState> = _uiState.asStateFlow()

    private var computeJob: Job? = null

    fun onInputChange(newText: String) {
        _uiState.update { it.copy(inputText = newText) }
        computeJob = launchToolsComputation(viewModelScope, toolsEngine, _uiState, computeJob)
    }

    fun onSelectTool(tool: TextTool) {
        _uiState.update { it.copy(selectedTool = tool) }
        computeJob = launchToolsComputation(viewModelScope, toolsEngine, _uiState, computeJob)
    }

    fun onToggleCaseSensitiveDedupe(caseSensitive: Boolean) {
        _uiState.update { it.copy(caseSensitiveDedupe = caseSensitive) }
        computeJob = launchToolsComputation(viewModelScope, toolsEngine, _uiState, computeJob)
    }

    fun onPasteFromClipboard() {
        val clipText = clipboardHelper.readPrimaryClipText()
        if (clipText.isNullOrEmpty()) {
            _uiState.update { it.copy(transientMessage = ToolsTransientMessage.CLIPBOARD_EMPTY) }
            return
        }
        _uiState.update { it.copy(inputText = clipText) }
        computeJob = launchToolsComputation(viewModelScope, toolsEngine, _uiState, computeJob)
    }

    fun onUseResultAsInput() {
        val currentResult = _uiState.value.result as? ToolResult.Success ?: return
        if (currentResult.isValidationOnly) return
        _uiState.update {
            it.copy(
                inputText = currentResult.output,
                selectedTool = null,
                result = null,
            )
        }
        computeJob = launchToolsComputation(viewModelScope, toolsEngine, _uiState, computeJob)
    }

    fun onCopyResult() {
        val currentResult = _uiState.value.result as? ToolResult.Success ?: return
        if (currentResult.output.isEmpty()) return
        clipboardHelper.copy(currentResult.output, isSensitive = false)
        _uiState.update { it.copy(transientMessage = ToolsTransientMessage.COPIED) }
    }

    fun onSaveResultAsNewClip() {
        val state = _uiState.value
        val currentResult = state.result as? ToolResult.Success ?: return
        if (!state.canSaveAsNewClip) return
        viewModelScope.launch {
            clipRepository.saveClip(
                content = currentResult.output,
                source = ClipSource.MANUAL,
            )
            _uiState.update { it.copy(transientMessage = ToolsTransientMessage.SAVED_AS_CLIP) }
        }
    }

    fun onClearSession() {
        computeJob?.cancel()
        computeJob = null
        _uiState.value = ToolsUiState()
    }

    fun onTransientMessageShown() {
        _uiState.update { it.copy(transientMessage = null) }
    }

    override fun onCleared() {
        onClearSession()
        super.onCleared()
    }
}

private fun launchToolsComputation(
    scope: kotlinx.coroutines.CoroutineScope,
    toolsEngine: ToolsEngine,
    uiState: MutableStateFlow<ToolsUiState>,
    previousJob: Job?,
): Job? {
    previousJob?.cancel()
    val snapshot = uiState.value
    val input = snapshot.inputText
    val tool = snapshot.selectedTool
    val caseSensitive = snapshot.caseSensitiveDedupe

    if (input.isEmpty()) {
        uiState.update {
            it.copy(
                stats = toolsEngine.computeStats(""),
                result = if (tool != null) ToolResult.Failure(ToolError.EMPTY_INPUT) else null,
                isProcessing = false,
            )
        }
        return null
    }

    uiState.update { it.copy(isProcessing = true) }
    return scope.launch {
        val stats = toolsEngine.computeStatsOffMain(input)
        val toolResult = tool?.let {
            toolsEngine.applyOffMain(
                tool = it,
                input = input,
                options = ToolOptions(caseSensitiveLineDedupe = caseSensitive),
            )
        }
        uiState.update {
            it.copy(
                stats = stats,
                result = toolResult,
                isProcessing = false,
            )
        }
    }
}
