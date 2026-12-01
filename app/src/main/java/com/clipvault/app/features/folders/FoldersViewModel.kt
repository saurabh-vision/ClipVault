package com.clipvault.app.features.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.RulesPreferenceState
import com.clipvault.app.features.rules.RuleAction
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Candidate folder selected for deletion, including affected item count for user confirmation.
 */
data class FolderDeleteCandidate(
    val folderWithCount: FolderWithCount,
    val unprotectedClipsCount: Int = 0,
    val referencingRulesCount: Int = 0,
)

/**
 * State for the folders management screen.
 */
data class FoldersUiState(
    val selectedScope: FolderScope = FolderScope.CLIPS,
    val folders: List<FolderWithCount> = emptyList(),
    val noFolderCount: Int = 0,
    val isVaultLocked: Boolean = false,
    val deleteCandidate: FolderDeleteCandidate? = null,
    val isEditorOpen: Boolean = false,
    val editingFolder: Folder? = null,
    val isLimitReached: Boolean = false,
)

/**
 * One-off UI events for user feedback.
 */
sealed interface FolderUiEvent {
    data class ShowSnackbar(val message: String) : FolderUiEvent
}

/**
 * ViewModel managing folders creation, editing, deletion, reordering, and scope switching.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("TooManyFunctions")
class FoldersViewModel @Inject constructor(
    private val folderRepository: FolderRepository,
    private val lockManager: LockManager,
    capturePreferences: CapturePreferences? = null,
) : ViewModel() {

    private val rulesStateFlow = capturePreferences?.rulesStateFlow ?: flowOf(RulesPreferenceState())

    private val _selectedScope = MutableStateFlow(FolderScope.CLIPS)
    val selectedScope: StateFlow<FolderScope> = _selectedScope.asStateFlow()

    private val _deleteCandidate = MutableStateFlow<FolderDeleteCandidate?>(null)
    val deleteCandidate: StateFlow<FolderDeleteCandidate?> = _deleteCandidate.asStateFlow()

    private val _isEditorOpen = MutableStateFlow(false)
    val isEditorOpen: StateFlow<Boolean> = _isEditorOpen.asStateFlow()

    private val _editingFolder = MutableStateFlow<Folder?>(null)
    val editingFolder: StateFlow<Folder?> = _editingFolder.asStateFlow()

    private val _events = MutableSharedFlow<FolderUiEvent>()
    val events: SharedFlow<FolderUiEvent> = _events.asSharedFlow()

    private val _isVaultLocked = lockManager.state
        .flatMapLatest { state ->
            flowOf(state !is LockState.Unlocked)
        }

    private val scopeDataFlow = _selectedScope.flatMapLatest { scope ->
        combine(
            folderRepository.observeFoldersWithCounts(scope),
            folderRepository.observeNoFolderCount(scope),
            ::Pair,
        )
    }

    private val editorAndRulesFlow = combine(
        _deleteCandidate,
        _isEditorOpen,
        _editingFolder,
        rulesStateFlow,
    ) { deleteCandidate, isEditorOpen, editingFolder, rulesState ->
        val enrichedCandidate = deleteCandidate?.let { cand ->
            if (cand.folderWithCount.folder.scope == FolderScope.CLIPS) {
                val folderId = cand.folderWithCount.folder.id
                val refCount = rulesState.rules.count { rule ->
                    rule.actions.any { action ->
                        action is RuleAction.MoveToFolder && action.folderId == folderId
                    }
                }
                cand.copy(referencingRulesCount = refCount)
            } else {
                cand
            }
        }
        Triple(enrichedCandidate, isEditorOpen, editingFolder)
    }

    val uiState: StateFlow<FoldersUiState> = combine(
        _selectedScope,
        scopeDataFlow,
        _isVaultLocked,
        editorAndRulesFlow,
    ) { scope, (folders, noFolderCount), isLocked, (deleteCandidate, isEditorOpen, editingFolder) ->
        val effectiveFolders = if (scope == FolderScope.VAULT && isLocked) emptyList() else folders
        val effectiveNoFolder = if (scope == FolderScope.VAULT && isLocked) 0 else noFolderCount
        FoldersUiState(
            selectedScope = scope,
            folders = effectiveFolders,
            noFolderCount = effectiveNoFolder,
            isVaultLocked = isLocked,
            deleteCandidate = deleteCandidate,
            isEditorOpen = isEditorOpen,
            editingFolder = editingFolder,
            isLimitReached = effectiveFolders.size >= FolderValidation.MAX_FOLDERS_PER_SCOPE,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FoldersUiState(),
    )

    fun selectScope(scope: FolderScope) {
        _selectedScope.value = scope
    }

    fun openCreateEditor() {
        if (uiState.value.isLimitReached) {
            viewModelScope.launch {
                _events.emit(FolderUiEvent.ShowSnackbar("Maximum 50 folders reached for this category"))
            }
            return
        }
        _editingFolder.value = null
        _isEditorOpen.value = true
    }

    fun openEditEditor(folder: Folder) {
        _editingFolder.value = folder
        _isEditorOpen.value = true
    }

    fun dismissEditor() {
        _isEditorOpen.value = false
        _editingFolder.value = null
    }

    fun saveFolder(name: String, iconKey: String, colorHex: String) {
        viewModelScope.launch {
            val currentEditing = _editingFolder.value
            val result = if (currentEditing != null) {
                folderRepository.updateFolder(
                    id = currentEditing.id,
                    name = name,
                    iconKey = iconKey,
                    colorHex = colorHex,
                )
            } else {
                folderRepository.createFolder(
                    scope = _selectedScope.value,
                    name = name,
                    iconKey = iconKey,
                    colorHex = colorHex,
                )
            }

            result.fold(
                onSuccess = {
                    dismissEditor()
                },
                onFailure = { error ->
                    _events.emit(FolderUiEvent.ShowSnackbar(error.message ?: "Failed to save folder"))
                },
            )
        }
    }

    fun requestDelete(folderWithCount: FolderWithCount) {
        _deleteCandidate.value = FolderDeleteCandidate(
            folderWithCount = folderWithCount,
            unprotectedClipsCount = 0,
        )
    }

    fun dismissDelete() {
        _deleteCandidate.value = null
    }

    fun confirmDelete() {
        val candidate = _deleteCandidate.value ?: return
        _deleteCandidate.value = null
        viewModelScope.launch {
            folderRepository.deleteFolder(candidate.folderWithCount.folder.id).fold(
                onSuccess = { summary ->
                    _events.emit(FolderUiEvent.ShowSnackbar("Deleted folder \"${summary.name}\""))
                },
                onFailure = { error ->
                    _events.emit(FolderUiEvent.ShowSnackbar(error.message ?: "Failed to delete folder"))
                },
            )
        }
    }

    fun moveUp(folderId: Long) {
        val currentList = uiState.value.folders
        val index = currentList.indexOfFirst { it.folder.id == folderId }
        if (index > 0) {
            val mutable = currentList.map { it.folder.id }.toMutableList()
            val temp = mutable[index]
            mutable[index] = mutable[index - 1]
            mutable[index - 1] = temp
            viewModelScope.launch {
                folderRepository.reorderFolders(_selectedScope.value, mutable)
            }
        }
    }

    fun moveDown(folderId: Long) {
        val currentList = uiState.value.folders
        val index = currentList.indexOfFirst { it.folder.id == folderId }
        if (index >= 0 && index < currentList.lastIndex) {
            val mutable = currentList.map { it.folder.id }.toMutableList()
            val temp = mutable[index]
            mutable[index] = mutable[index + 1]
            mutable[index + 1] = temp
            viewModelScope.launch {
                folderRepository.reorderFolders(_selectedScope.value, mutable)
            }
        }
    }

    fun addSuggestedFolders() {
        viewModelScope.launch {
            folderRepository.addSuggestedFolders(_selectedScope.value).fold(
                onSuccess = { count ->
                    _events.emit(FolderUiEvent.ShowSnackbar("Added $count starter folders"))
                },
                onFailure = { error ->
                    _events.emit(FolderUiEvent.ShowSnackbar(error.message ?: "Failed to add starter folders"))
                },
            )
        }
    }
}

