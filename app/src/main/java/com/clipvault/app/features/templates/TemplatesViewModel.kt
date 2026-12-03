package com.clipvault.app.features.templates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.TemplatePreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.folders.FolderWithCount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TemplateSheetState(
    val activeForUse: Template? = null,
    val activeSavedValues: Map<String, String> = emptyMap(),
    val editingTemplate: Template? = null,
    val isEditorOpen: Boolean = false,
    val importPreview: TemplateTransfer.TemplateImportPreview? = null,
)

data class TemplatesUiState(
    val templates: List<Template> = emptyList(),
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val sortOrder: TemplateSortOrder = TemplateSortOrder.RECENT,
    val totalCount: Int = 0,
    val activeTemplateForUse: Template? = null,
    val activeSavedValues: Map<String, String> = emptyMap(),
    val editingTemplate: Template? = null,
    val isEditorOpen: Boolean = false,
    val importPreview: TemplateTransfer.TemplateImportPreview? = null,
    val selectedFolderId: Long? = null,
    val folders: List<FolderWithCount> = emptyList(),
    val latestClipText: String? = null,
    val isHintDismissed: Boolean = false,
)

sealed interface TemplateUiEvent {
    data class ShowSnackbar(val message: String, val actionLabel: String? = null) : TemplateUiEvent
    data class CopyToClipboard(val text: String) : TemplateUiEvent
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
@Suppress("TooManyFunctions")
class TemplatesViewModel @Inject constructor(
    private val repository: TemplateRepository,
    private val clipboardHelper: ClipboardHelper,
    private val folderRepository: FolderRepository? = null,
    private val clipRepository: ClipRepository? = null,
    private val templatePreferences: TemplatePreferences? = null,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _favoritesOnly = MutableStateFlow(false)
    val favoritesOnly: StateFlow<Boolean> = _favoritesOnly.asStateFlow()

    private val _selectedFolderId = MutableStateFlow<Long?>(null)
    private val _sortOrder = MutableStateFlow(TemplateSortOrder.RECENT)

    private val _sheetState = MutableStateFlow(TemplateSheetState())

    private val _events = MutableSharedFlow<TemplateUiEvent>()
    val events: SharedFlow<TemplateUiEvent> = _events.asSharedFlow()

    private var recentlyDeletedTemplate: Template? = null

    private val debouncedQuery = _searchQuery
        .debounce(250L)
        .distinctUntilChanged()

    private val foldersFlow = folderRepository?.observeFoldersWithCounts(FolderScope.TEMPLATES)
        ?: kotlinx.coroutines.flow.flowOf(emptyList())

    private val latestClipFlow = clipRepository?.observeActive()
        ?.map { clips -> clips.firstOrNull { !it.isSensitive }?.content }
        ?: kotlinx.coroutines.flow.flowOf(null)

    private val hintDismissedFlow = templatePreferences?.hintDismissedFlow
        ?: kotlinx.coroutines.flow.flowOf(true)

    private val templatesFlow: Flow<List<Template>> = combine(
        debouncedQuery,
        _favoritesOnly,
        _selectedFolderId,
        _sortOrder,
    ) { query, favorites, folderId, sortOrder ->
        Quad(query, favorites, folderId, sortOrder)
    }.flatMapLatest { (query, favorites, folderId, sortOrder) ->
        val q = query.takeIf { it.isNotBlank() }
        repository.observeTemplates(query = q, favoritesOnly = favorites)
            .map { list: List<Template> ->
                val folderFiltered = when {
                    folderId == null -> list
                    folderId == -1L -> list.filter { it.folderId == null }
                    else -> list.filter { it.folderId == folderId }
                }
                sortTemplates(folderFiltered, sortOrder)
            }
    }

    private val filterFlow = combine(_searchQuery, _favoritesOnly, _sortOrder, ::Triple)
    private val folderUiFlow = combine(_selectedFolderId, foldersFlow, ::Pair)
    private val extraUiFlow = combine(latestClipFlow, hintDismissedFlow, ::Pair)

    val uiState: StateFlow<TemplatesUiState> = combine(
        templatesFlow,
        filterFlow,
        _sheetState,
        folderUiFlow,
        extraUiFlow,
    ) { list, (query, favorites, sortOrder), sheetState, (folderId, folders), (latestClip, hintDismissed) ->
        TemplatesUiState(
            templates = list,
            searchQuery = query,
            favoritesOnly = favorites,
            sortOrder = sortOrder,
            totalCount = list.size,
            activeTemplateForUse = sheetState.activeForUse,
            activeSavedValues = sheetState.activeSavedValues,
            editingTemplate = sheetState.editingTemplate,
            isEditorOpen = sheetState.isEditorOpen,
            importPreview = sheetState.importPreview,
            selectedFolderId = folderId,
            folders = folders,
            latestClipText = latestClip,
            isHintDismissed = hintDismissed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TemplatesUiState(),
    )

    fun onSortOrderChanged(order: TemplateSortOrder) {
        _sortOrder.value = order
    }

    fun onDismissHint() {
        viewModelScope.launch {
            templatePreferences?.setHintDismissed(true)
        }
    }

    fun onSelectFolderId(folderId: Long?) {
        _selectedFolderId.value = folderId
    }

    fun moveTemplateToFolder(templateId: Long, folderId: Long?) {
        viewModelScope.launch {
            folderRepository?.moveItems(FolderScope.TEMPLATES, listOf(templateId), folderId)
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onToggleFavoritesOnly() {
        _favoritesOnly.update { !it }
    }

    fun onOpenEditor(template: Template? = null) {
        _sheetState.update {
            it.copy(
                editingTemplate = template,
                isEditorOpen = true,
            )
        }
    }

    fun onCloseEditor() {
        _sheetState.update {
            it.copy(
                editingTemplate = null,
                isEditorOpen = false,
            )
        }
    }

    fun onSaveTemplate(
        title: String,
        body: String,
        isFavorite: Boolean,
        folderId: Long? = _sheetState.value.editingTemplate?.folderId,
    ) {
        viewModelScope.launch {
            val current = _sheetState.value.editingTemplate
            val result = if (current != null) {
                repository.updateTemplate(
                    id = current.id,
                    title = title,
                    body = body,
                    isFavorite = isFavorite,
                    folderId = folderId,
                )
            } else {
                repository.createTemplate(
                    title = title,
                    body = body,
                    isFavorite = isFavorite,
                    folderId = folderId,
                ).map { }
            }

            if (result.isSuccess) {
                onCloseEditor()
                val msg = if (current != null) "Template updated" else "Template created"
                _events.emit(TemplateUiEvent.ShowSnackbar(msg))
            } else {
                val error = result.exceptionOrNull()?.message ?: "Failed to save template"
                _events.emit(TemplateUiEvent.ShowSnackbar(error))
            }
        }
    }

    fun onOpenUseSheet(template: Template) {
        viewModelScope.launch {
            val saved = templatePreferences?.getSavedValues(template.id).orEmpty()
            _sheetState.update {
                it.copy(
                    activeForUse = template,
                    activeSavedValues = saved,
                )
            }
        }
    }

    fun onCloseUseSheet() {
        _sheetState.update {
            it.copy(
                activeForUse = null,
                activeSavedValues = emptyMap(),
            )
        }
    }

    fun onSaveTemplateValues(templateId: Long, values: Map<String, String>) {
        viewModelScope.launch {
            templatePreferences?.saveValues(templateId, values)
        }
    }

    fun onSaveAsClip(renderedText: String, templateId: Long) {
        if (renderedText.isBlank()) return
        viewModelScope.launch {
            clipRepository?.saveClip(
                content = renderedText,
                source = ClipSource.MANUAL,
            )
            repository.markUsed(templateId)
            _events.emit(TemplateUiEvent.ShowSnackbar("Saved as clip"))
        }
    }

    fun onCopyRendered(renderedText: String, templateId: Long) {
        clipboardHelper.copy(text = renderedText, isSensitive = false)
        viewModelScope.launch {
            repository.markUsed(templateId)
            _events.emit(TemplateUiEvent.ShowSnackbar("Copied to clipboard"))
        }
    }

    fun onToggleFavorite(template: Template) {
        viewModelScope.launch {
            repository.toggleFavorite(template.id)
        }
    }

    fun onDuplicateTemplate(template: Template) {
        viewModelScope.launch {
            val result = repository.duplicateTemplate(template.id)
            if (result.isSuccess) {
                _events.emit(TemplateUiEvent.ShowSnackbar("Duplicated '${template.title}'"))
            } else {
                val msg = result.exceptionOrNull()?.message ?: "Failed to duplicate template"
                _events.emit(TemplateUiEvent.ShowSnackbar(msg))
            }
        }
    }

    fun onDeleteTemplate(template: Template) {
        viewModelScope.launch {
            recentlyDeletedTemplate = template
            repository.deleteTemplate(template.id)
            _events.emit(
                TemplateUiEvent.ShowSnackbar(
                    message = "Deleted '${template.title}'",
                    actionLabel = "Undo",
                ),
            )
        }
    }

    fun onUndoDelete() {
        val toRestore = recentlyDeletedTemplate ?: return
        recentlyDeletedTemplate = null
        viewModelScope.launch {
            repository.createTemplate(
                title = toRestore.title,
                body = toRestore.body,
                isFavorite = toRestore.isFavorite,
            )
        }
    }

    fun onInsertExamples() {
        viewModelScope.launch {
            val result = repository.insertExampleTemplates()
            if (result.isSuccess) {
                val count = result.getOrThrow()
                _events.emit(TemplateUiEvent.ShowSnackbar("Loaded $count example templates"))
            } else {
                val msg = result.exceptionOrNull()?.message ?: "Failed to load examples"
                _events.emit(TemplateUiEvent.ShowSnackbar(msg))
            }
        }
    }

    fun onExportTemplates(onJsonReady: (String) -> Unit) {
        viewModelScope.launch {
            val all = repository.getAllSync()
            val json = TemplateTransfer.exportToJson(all, System.currentTimeMillis())
            onJsonReady(json)
        }
    }

    fun onImportJsonPicked(jsonString: String) {
        viewModelScope.launch {
            val parseResult = TemplateTransfer.parseImport(jsonString)
            if (parseResult.isFailure) {
                val error = parseResult.exceptionOrNull()?.message ?: "Failed to parse template file"
                _events.emit(TemplateUiEvent.ShowSnackbar(error))
                return@launch
            }
            val existing = repository.getAllSync()
            val preview = TemplateTransfer.previewImport(parseResult.getOrThrow(), existing)
            _sheetState.update { it.copy(importPreview = preview) }
        }
    }

    fun onDismissImportPreview() {
        _sheetState.update { it.copy(importPreview = null) }
    }

    fun onConfirmImport(resolution: TemplateTransfer.ConflictResolution) {
        val preview = _sheetState.value.importPreview ?: return
        viewModelScope.launch {
            val applyRes = TemplateTransfer.applyImport(preview.candidates, resolution, repository)
            _sheetState.update { it.copy(importPreview = null) }
            if (applyRes.isSuccess) {
                val res = applyRes.getOrThrow()
                _events.emit(
                    TemplateUiEvent.ShowSnackbar(
                        "Imported: ${res.importedCount}, Overwritten: ${res.overwrittenCount}, " +
                            "Renamed: ${res.renamedCount}, Skipped: ${res.skippedCount}",
                    ),
                )
            } else {
                _events.emit(TemplateUiEvent.ShowSnackbar("Import failed"))
            }
        }
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
