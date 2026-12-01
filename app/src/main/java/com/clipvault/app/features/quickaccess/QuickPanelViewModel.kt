package com.clipvault.app.features.quickaccess

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.features.clips.ClipRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State for the transient Quick Clips bottom panel.
 */
data class QuickPanelUiState(
    val clips: List<Clip> = emptyList(),
    val isDatabaseReady: Boolean = false,
    val isLoading: Boolean = true,
)

/**
 * ViewModel managing the casual Quick Clips panel invoked from tiles or shortcuts.
 *
 * Guarantees:
 * - Never loads vault credentials or sensitive clips.
 * - Caps results at 10 items.
 */
@HiltViewModel
class QuickPanelViewModel @Inject constructor(
    private val clipRepository: ClipRepository,
    private val databaseProvider: DatabaseProvider,
    private val clipboardHelper: ClipboardHelper,
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuickPanelUiState())
    val uiState: StateFlow<QuickPanelUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            databaseProvider.state.collectLatest { dbState ->
                val isReady = dbState is DatabaseState.Ready
                _uiState.update { it.copy(isDatabaseReady = isReady) }
                if (isReady) {
                    clipRepository.observeActive().collectLatest { activeClips ->
                        val ranked = WidgetData.filterAndRankClips(
                            clips = activeClips,
                            limit = WidgetData.DEFAULT_PANEL_LIMIT,
                            includeFavorites = true,
                        )
                        _uiState.update {
                            it.copy(
                                clips = ranked,
                                isLoading = false,
                            )
                        }
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false, clips = emptyList()) }
                }
            }
        }
    }

    fun copyClip(clip: Clip) {
        clipboardHelper.copy(clip.content, false)
    }
}

