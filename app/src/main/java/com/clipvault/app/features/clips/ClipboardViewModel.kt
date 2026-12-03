package com.clipvault.app.features.clips

import android.content.Intent
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.SearchQueryBuilder
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.OnboardingPreferences
import com.clipvault.app.data.local.RetentionPreferences
import com.clipvault.app.data.local.SearchPreferences
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.ToolsPreferences
import com.clipvault.app.data.local.ToolsSettings
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.folders.Folder
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.folders.FolderWithCount
import com.clipvault.app.features.keyboard.KeyboardStatusChecker
import com.clipvault.app.features.onboarding.SetupStatusDetector
import com.clipvault.app.features.tools.LaunchResult
import com.clipvault.app.features.tools.MergeConfig
import com.clipvault.app.features.tools.MergeOrder
import com.clipvault.app.features.tools.MergeResult
import com.clipvault.app.features.tools.MergeSeparator
import com.clipvault.app.features.tools.MergeUtils
import com.clipvault.app.features.tools.RejectionReason
import com.clipvault.app.features.tools.SmartAction
import com.clipvault.app.features.tools.SmartActionLauncher
import com.clipvault.app.features.tools.SmartActionType
import com.clipvault.app.features.tools.SmartActions
import com.clipvault.app.features.tools.ToolsEngine
import com.clipvault.app.features.tools.UpiPaymentInfo
import com.clipvault.app.features.tools.UrlAssessment
import com.clipvault.app.features.tools.UrlTools
import com.clipvault.app.security.VaultKeyManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class SearchTrigger(val query: String, val immediate: Boolean = false)

private data class PendingUpi(val clipId: Long, val info: UpiPaymentInfo)

private data class PendingLookalike(val clipId: Long, val assessment: UrlAssessment)

private data class SearchState(
    val rawQuery: String,
    val effectiveQuery: String,
    val dateFilter: DateFilter,
    val recentSearches: List<String>,
)

private data class ClipsFilterState(
    val filter: ClipFilter,
    val dateFilter: DateFilter,
    val effectiveQuery: String,
    val folderId: Long?,
)

/**
 * ViewModel managing clipboard history state, category filtering, search, and selection actions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList")
class ClipboardViewModel(
    private val clipRepository: ClipRepository,
    private val searchPreferences: SearchPreferences,
    private val retentionPreferences: RetentionPreferences,
    private val timeProvider: TimeProvider,
    private val savedStateHandle: SavedStateHandle,
    tickerFlow: Flow<Long>?,
    private val securityPreferences: SecurityPreferences? = null,
    private val secureClipboardClearer: SecureClipboardClearer? = null,
    private val folderRepository: FolderRepository? = null,
    private val toolsPreferences: ToolsPreferences? = null,
    val toolsEngine: ToolsEngine = ToolsEngine(),
    private val smartActionLauncher: SmartActionLauncher? = null,
    private val clipboardHelper: ClipboardHelper? = null,
    private val keyboardStatusChecker: KeyboardStatusChecker? = null,
    private val vaultKeyManager: VaultKeyManager? = null,
    private val onboardingPreferences: OnboardingPreferences? = null,
) : ViewModel() {

    @Inject
    constructor(
        clipRepository: ClipRepository,
        searchPreferences: SearchPreferences,
        retentionPreferences: RetentionPreferences,
        timeProvider: TimeProvider,
        savedStateHandle: SavedStateHandle,
        securityPreferences: SecurityPreferences,
        secureClipboardClearer: SecureClipboardClearer,
        folderRepository: FolderRepository,
        toolsPreferences: ToolsPreferences,
        toolsEngine: ToolsEngine,
        smartActionLauncher: SmartActionLauncher,
        clipboardHelper: ClipboardHelper,
        keyboardStatusChecker: KeyboardStatusChecker,
        vaultKeyManager: VaultKeyManager,
        onboardingPreferences: OnboardingPreferences,
    ) : this(
        clipRepository = clipRepository,
        searchPreferences = searchPreferences,
        retentionPreferences = retentionPreferences,
        timeProvider = timeProvider,
        savedStateHandle = savedStateHandle,
        tickerFlow = null,
        securityPreferences = securityPreferences,
        secureClipboardClearer = secureClipboardClearer,
        folderRepository = folderRepository,
        toolsPreferences = toolsPreferences,
        toolsEngine = toolsEngine,
        smartActionLauncher = smartActionLauncher,
        clipboardHelper = clipboardHelper,
        keyboardStatusChecker = keyboardStatusChecker,
        vaultKeyManager = vaultKeyManager,
        onboardingPreferences = onboardingPreferences,
    )

    private val currentFilter = MutableStateFlow(ClipFilter.ALL)
    private val currentDateFilter = MutableStateFlow(DateFilter.ANY)
    private val selectedFolderId = MutableStateFlow<Long?>(null)
    private val selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val userMessage = MutableStateFlow<UiMessage?>(null)
    private val pendingUpiState = MutableStateFlow<PendingUpi?>(null)
    private val pendingLookalikeState = MutableStateFlow<PendingLookalike?>(null)
    private val setupStatusState = MutableStateFlow(SetupStatus())

    private var lastTrashedIds: List<Long> = emptyList()
    private var lastMarkedClipId: Long? = null
    private var lastMarkedAtMillis: Long = 0L

    val searchQuery: StateFlow<String> = savedStateHandle.getStateFlow(KEY_SEARCH_QUERY, "")

    private val searchTrigger = MutableStateFlow(
        SearchTrigger(
            query = savedStateHandle.get<String>(KEY_SEARCH_QUERY) ?: "",
            immediate = true,
        ),
    )

    private val effectiveQueryFlow: Flow<String> = searchTrigger
        .flatMapLatest { trigger ->
            if (trigger.immediate || trigger.query.isBlank()) {
                flowOf(trigger.query)
            } else {
                flow {
                    delay(DEBOUNCE_MILLIS)
                    emit(trigger.query)
                }
            }
        }
        .distinctUntilChanged()

    private val minuteTickerFlow: Flow<Long> = tickerFlow ?: flow {
        while (currentCoroutineContext().isActive) {
            emit(timeProvider.nowMillis())
            delay(TICKER_INTERVAL_MILLIS)
        }
    }

    private val foldersWithCountsFlow: Flow<List<FolderWithCount>> =
        folderRepository?.observeFoldersWithCounts(FolderScope.CLIPS) ?: flowOf(emptyList())

    private val foldersMapFlow: Flow<Map<Long, Folder>> =
        folderRepository?.observeFolders(FolderScope.CLIPS)?.map { list -> list.associateBy { it.id } }
            ?: flowOf(emptyMap())

    private val clipsFlow = combine(
        currentFilter,
        currentDateFilter,
        effectiveQueryFlow,
        selectedFolderId,
    ) { filter, dateFilter, effectiveQuery, folderId ->
        ClipsFilterState(filter, dateFilter, effectiveQuery, folderId)
    }.flatMapLatest { state ->
        val baseFlow = if (state.effectiveQuery.isBlank() && state.dateFilter == DateFilter.ANY) {
            when (state.filter) {
                ClipFilter.ALL -> clipRepository.observeActive()
                ClipFilter.PINNED -> clipRepository.observePinned()
                ClipFilter.FAVORITES -> clipRepository.observeFavorites()
                ClipFilter.TRASH -> clipRepository.observeTrash()
                ClipFilter.OTP -> clipRepository.observeByType(ClipType.OTP)
                ClipFilter.URL -> clipRepository.observeByType(ClipType.URL)
                ClipFilter.PHONE -> clipRepository.observeByType(ClipType.PHONE)
                ClipFilter.EMAIL -> clipRepository.observeByType(ClipType.EMAIL)
                ClipFilter.UPI -> clipRepository.observeByType(ClipType.UPI)
                ClipFilter.OTHER -> clipRepository.observeByType(ClipType.OTHER)
            }
        } else {
            clipRepository.search(
                query = state.effectiveQuery,
                filter = state.filter,
                dateFilter = state.dateFilter,
            )
        }
        baseFlow.map { list ->
            when {
                state.folderId == null -> list
                state.folderId == -1L -> list.filter { it.folderId == null }
                else -> list.filter { it.folderId == state.folderId }
            }
        }
    }

    private val refreshedClipsFlow = combine(
        clipsFlow,
        minuteTickerFlow,
        retentionPreferences.retentionSettingsFlow,
    ) { clips, now, settings ->
        if (settings.autoDeleteExpired) {
            clips.filter { it.expiresAt == null || it.expiresAt > now }
        } else {
            clips
        }
    }

    private val searchStateFlow: Flow<SearchState> = combine(
        searchQuery,
        effectiveQueryFlow,
        currentDateFilter,
        searchPreferences.recentSearchesFlow,
    ) { rawQuery, effectiveQuery, dateFilter, recentSearches ->
        SearchState(
            rawQuery = rawQuery,
            effectiveQuery = effectiveQuery,
            dateFilter = dateFilter,
            recentSearches = recentSearches,
        )
    }

    private val coreUiFlow = combine(
        currentFilter,
        selectedIds,
        userMessage,
    ) { filter, selected, message ->
        Triple(filter, selected, message)
    }

    private val tickerAndRetentionFlow = combine(
        retentionPreferences.retentionSettingsFlow,
        minuteTickerFlow,
    ) { settings, now -> settings to now }

    private val foldersUiFlow = combine(
        foldersWithCountsFlow,
        foldersMapFlow,
        selectedFolderId,
    ) { folders, foldersMap, folderId ->
        Triple(folders, foldersMap, folderId)
    }

    private val dataFlow = combine(
        refreshedClipsFlow,
        clipRepository.observeCounts(),
        searchStateFlow,
        ::Triple,
    )

    private data class ToolsAndSetupState(
        val toolsSettings: ToolsSettings,
        val pendingUpi: PendingUpi?,
        val pendingLookalike: PendingLookalike?,
        val setupStatus: SetupStatus,
    )

    private val toolsUiFlow = combine(
        toolsPreferences?.toolsSettingsFlow ?: flowOf(ToolsSettings()),
        pendingUpiState,
        pendingLookalikeState,
        setupStatusState,
        ::ToolsAndSetupState,
    )

    val uiState: StateFlow<ClipboardUiState> = combine(
        dataFlow,
        coreUiFlow,
        tickerAndRetentionFlow,
        foldersUiFlow,
        toolsUiFlow,
    ) { data, coreUi, ticker, foldersUi, toolsUi ->
        val (clips, counts, search) = data
        val (filter, selected, message) = coreUi
        val (retentionSettings, now) = ticker
        val (folders, foldersMap, folderId) = foldersUi
        val isSearching = search.rawQuery.isNotBlank() || search.dateFilter != DateFilter.ANY
        val matchedTerms = if (search.effectiveQuery.isNotBlank()) {
            SearchQueryBuilder.extractSearchTerms(search.effectiveQuery)
        } else {
            emptyList()
        }

        ClipboardUiState(
            clips = clips,
            filter = filter,
            selectedIds = selected,
            isSelectionMode = selected.isNotEmpty(),
            isLoading = false,
            counts = counts,
            userMessage = message,
            searchQuery = search.rawQuery,
            isSearching = isSearching,
            matchedTerms = matchedTerms,
            dateFilter = search.dateFilter,
            recentSearches = search.recentSearches,
            trashRetention = retentionSettings.trashRetention,
            nowMillis = now,
            selectedFolderId = folderId,
            folders = folders,
            foldersMap = foldersMap,
            toolsSettings = toolsUi.toolsSettings,
            pendingUpiConfirm = toolsUi.pendingUpi?.info,
            pendingLookalikeConfirm = toolsUi.pendingLookalike?.assessment,
            setupStatus = toolsUi.setupStatus,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = ClipboardUiState(isLoading = true),
    )

    fun refreshSetupStatus() {
        val checker = keyboardStatusChecker
        val vault = vaultKeyManager
        if (checker == null && vault == null && onboardingPreferences == null) return
        viewModelScope.launch {
            val prefs = onboardingPreferences?.onboardingStateFlow?.first()
            val manufacturer = Build.MANUFACTURER.orEmpty()
            setupStatusState.value = SetupStatus(
                isKeyboardEnabled = checker?.isEnabled() ?: true,
                isKeyboardSelected = checker?.isSelected() ?: true,
                isVaultSetUp = vault?.isVaultSetUp() ?: true,
                isTileConfirmed = prefs?.tileConfirmed ?: false,
                isOemDevice = SetupStatusDetector.isAggressiveBatteryOem(manufacturer),
                isOemTipDismissed = prefs?.oemTipDismissed ?: true,
                oemName = SetupStatusDetector.formatOemName(manufacturer),
            )
        }
    }

    fun dismissOemTip() {
        setupStatusState.update { it.copy(isOemTipDismissed = true) }
        viewModelScope.launch {
            onboardingPreferences?.setOemTipDismissed(true)
        }
    }

    fun createInputMethodSettingsIntent(): Intent? =
        keyboardStatusChecker?.createInputMethodSettingsIntent()

    fun showInputMethodPicker() {
        keyboardStatusChecker?.showInputMethodPicker()
    }

    fun onSelectFolderId(id: Long?) {
        selectedFolderId.value = id
        selectedIds.value = emptySet()
    }

    fun moveSelectedToFolder(targetFolderId: Long?) {
        val idsToMove = selectedIds.value.toList()
        if (idsToMove.isEmpty()) return
        viewModelScope.launch {
            folderRepository?.moveItems(FolderScope.CLIPS, idsToMove, targetFolderId)
            selectedIds.value = emptySet()
        }
    }

    fun moveClipToFolder(clipId: Long, targetFolderId: Long?) {
        viewModelScope.launch {
            folderRepository?.moveItems(FolderScope.CLIPS, listOf(clipId), targetFolderId)
        }
    }

    fun onSearchQueryChange(query: String) {
        savedStateHandle[KEY_SEARCH_QUERY] = query
        selectedIds.value = emptySet()
        searchTrigger.value = SearchTrigger(query, immediate = false)
    }

    fun onSubmitSearch(query: String) {
        val trimmed = query.trim()
        savedStateHandle[KEY_SEARCH_QUERY] = trimmed
        selectedIds.value = emptySet()
        searchTrigger.value = SearchTrigger(trimmed, immediate = true)
        if (trimmed.isNotBlank()) {
            viewModelScope.launch {
                searchPreferences.addSearchQuery(trimmed)
            }
        }
    }

    fun onClearSearch() {
        savedStateHandle[KEY_SEARCH_QUERY] = ""
        selectedIds.value = emptySet()
        searchTrigger.value = SearchTrigger("", immediate = true)
    }

    fun onDateFilterChange(filter: DateFilter) {
        currentDateFilter.value = filter
        selectedIds.value = emptySet()
    }

    fun onRemoveRecentSearch(query: String) {
        viewModelScope.launch {
            searchPreferences.removeSearchQuery(query)
        }
    }

    fun onClearRecentSearches() {
        viewModelScope.launch {
            searchPreferences.clearRecentSearches()
        }
    }

    fun onFilterChange(filter: ClipFilter) {
        currentFilter.value = filter
        selectedIds.value = emptySet()
    }

    fun onAddClip(content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.saveClip(
                    content = content,
                    source = ClipSource.MANUAL,
                    options = SaveOptions(
                        ruleContext = com.clipvault.app.features.rules.RuleContext(ClipSource.MANUAL),
                    ),
                )
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to save clip")
            }
        }
    }

    fun onTogglePin(clip: Clip) {
        viewModelScope.launch {
            runCatching {
                clipRepository.setPinned(clip.id, !clip.isPinned)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to update pin state")
            }
        }
    }

    fun onToggleFavorite(clip: Clip) {
        viewModelScope.launch {
            runCatching {
                clipRepository.setFavorite(clip.id, !clip.isFavorite)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to update favorite state")
            }
        }
    }

    fun onUpdateClipContent(clipId: Long, newContent: String) {
        if (newContent.isBlank()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.updateContent(clipId, newContent)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to update clip")
            }
        }
    }

    fun onClipClick(clip: Clip) {
        if (selectedIds.value.isNotEmpty()) {
            onToggleSelection(clip.id)
        } else {
            viewModelScope.launch {
                runCatching {
                    clipRepository.markUsed(clip.id)
                }
            }
        }
    }

    fun onToggleSelection(id: Long) {
        selectedIds.update { current ->
            if (current.contains(id)) current - id else current + id
        }
    }

    fun onClearSelection() {
        selectedIds.value = emptySet()
    }

    fun onSelectAll(ids: Collection<Long> = uiState.value.clips.map { it.id }) {
        selectedIds.value = ids.toSet()
    }

    fun onTrashClip(id: Long) {
        viewModelScope.launch {
            runCatching {
                clipRepository.moveToTrash(listOf(id))
                lastTrashedIds = listOf(id)
                userMessage.value = UiMessage.MovedToTrash(1, listOf(id))
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to move item to trash")
            }
        }
    }

    fun onTrashSelected() {
        val idsToTrash = selectedIds.value.toList()
        if (idsToTrash.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.moveToTrash(idsToTrash)
                lastTrashedIds = idsToTrash
                selectedIds.value = emptySet()
                userMessage.value = UiMessage.MovedToTrash(idsToTrash.size, idsToTrash)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to move items to trash")
            }
        }
    }

    fun onRestoreClip(id: Long) {
        viewModelScope.launch {
            runCatching {
                clipRepository.restore(listOf(id))
                userMessage.value = UiMessage.Restored(1)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to restore item")
            }
        }
    }

    fun onRestoreSelected() {
        val idsToRestore = selectedIds.value.toList()
        if (idsToRestore.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.restore(idsToRestore)
                selectedIds.value = emptySet()
                userMessage.value = UiMessage.Restored(idsToRestore.size)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to restore items")
            }
        }
    }

    fun onDeleteClipPermanently(id: Long) {
        viewModelScope.launch {
            runCatching {
                clipRepository.deletePermanently(listOf(id))
                userMessage.value = UiMessage.DeletedPermanently(1)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to delete item")
            }
        }
    }

    fun onDeleteSelectedPermanently() {
        val idsToDelete = selectedIds.value.toList()
        if (idsToDelete.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.deletePermanently(idsToDelete)
                selectedIds.value = emptySet()
                userMessage.value = UiMessage.DeletedPermanently(idsToDelete.size)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to delete items")
            }
        }
    }

    fun onEmptyTrash() {
        viewModelScope.launch {
            runCatching {
                clipRepository.emptyTrash()
                selectedIds.value = emptySet()
                userMessage.value = UiMessage.TrashEmptied
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to empty trash")
            }
        }
    }

    fun onUndoTrash() {
        val idsToRestore = lastTrashedIds.toList()
        if (idsToRestore.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.restore(idsToRestore)
                lastTrashedIds = emptyList()
                userMessage.value = UiMessage.Restored(idsToRestore.size)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to restore items")
            }
        }
    }

    fun onClipCopied(clip: Clip) {
        viewModelScope.launch {
            if (clip.isSensitive && securityPreferences != null && secureClipboardClearer != null) {
                val settings = securityPreferences.securitySettingsFlow.first()
                if (settings.applyToSensitiveClips && settings.clearDelay != ClearDelay.OFF) {
                    val hash = ContentHasher.sha256Hex(ContentHasher.normalize(clip.content))
                    secureClipboardClearer.scheduleClear(hash, settings.clearDelay)
                    userMessage.value = UiMessage.CopiedWithClear(settings.clearDelay)
                    return@launch
                }
            }
            userMessage.value = UiMessage.Copied
        }
    }

    fun onShowCopiedMessage() {
        userMessage.value = UiMessage.Copied
    }

    fun setClipExpiry(id: Long, durationMillis: Long?) {
        viewModelScope.launch {
            runCatching {
                clipRepository.setExpiry(listOf(id), durationMillis)
                userMessage.value = UiMessage.ExpiryUpdated(hasExpiry = durationMillis != null)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to update expiry")
            }
        }
    }

    fun setSelectedExpiry(durationMillis: Long?) {
        val ids = selectedIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.setExpiry(ids, durationMillis)
                selectedIds.value = emptySet()
                userMessage.value = UiMessage.ExpiryUpdated(hasExpiry = durationMillis != null)
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to update expiry")
            }
        }
    }

    fun onUserMessageShown() {
        userMessage.value = null
    }

    fun copyRawText(text: String) {
        clipboardHelper?.copy(text, isSensitive = false)
        userMessage.value = UiMessage.Copied
    }

    fun onSmartAction(
        clip: Clip,
        action: SmartAction,
        launcherOverride: SmartActionLauncher? = null,
    ) {
        if (clip.isSensitive || clip.isTrashed) return
        val launcher = launcherOverride ?: smartActionLauncher ?: return
        when (
            val outcome = ClipboardSmartActionRunner.dispatch(
                clipId = clip.id,
                action = action,
                settings = uiState.value.toolsSettings,
                launcher = launcher,
                clipboardHelper = clipboardHelper,
            )
        ) {
            is SmartActionOutcome.Message -> userMessage.value = outcome.message
            is SmartActionOutcome.CopiedAndMarkUsed -> {
                markUsedDebounced(clip.id)
                userMessage.value = UiMessage.Copied
            }
            is SmartActionOutcome.Launched -> recordLaunch(clip.id, outcome.result)
            is SmartActionOutcome.NeedUpiConfirm -> pendingUpiState.value = outcome.pending
            is SmartActionOutcome.NeedLookalikeConfirm -> pendingLookalikeState.value = outcome.pending
        }
    }

    fun onConfirmPendingUpi(launcherOverride: SmartActionLauncher? = null) {
        val pending = pendingUpiState.value ?: return
        pendingUpiState.value = null
        val launcher = launcherOverride ?: smartActionLauncher ?: return
        recordLaunch(pending.clipId, launcher.openUpi(pending.info.launchUri))
    }

    fun onDismissPendingUpi() {
        pendingUpiState.value = null
    }

    fun onConfirmPendingLookalike(launcherOverride: SmartActionLauncher? = null) {
        val pending = pendingLookalikeState.value ?: return
        pendingLookalikeState.value = null
        val launcher = launcherOverride ?: smartActionLauncher ?: return
        recordLaunch(pending.clipId, launcher.openUrl(pending.assessment.normalizedUrl))
    }

    fun onDismissPendingLookalike() {
        pendingLookalikeState.value = null
    }

    fun onSaveToolOutputAsNewClip(content: String) =
        saveManualClip(content, clearSelection = false, successMessage = UiMessage.SavedAsNewClip)

    fun orderedSelectedClips(): List<Clip> {
        val selected = selectedIds.value
        if (selected.isEmpty()) return emptyList()
        val byId = uiState.value.clips.associateBy { it.id }
        return selected.mapNotNull { byId[it] }
    }

    fun onSaveMergedClip(mergedText: String) =
        saveManualClip(mergedText, clearSelection = true, successMessage = UiMessage.MergedSaved)

    fun onCopyMergedClip(mergedText: String) {
        if (mergedText.isEmpty()) return
        clipboardHelper?.copy(mergedText, isSensitive = false)
        selectedIds.value = emptySet()
        userMessage.value = UiMessage.Copied
    }

    fun onCopyAllSelected() {
        val merged = ClipboardSmartActionRunner.mergeInSelectionOrder(orderedSelectedClips())
        if (merged.mergedCount == 0) {
            userMessage.value = UiMessage.NothingToMergeOrCopy
            return
        }
        clipboardHelper?.copy(merged.text, isSensitive = false)
        selectedIds.value = emptySet()
        userMessage.value = UiMessage.CopiedCount(merged.mergedCount, merged.skippedSensitiveCount)
    }

    fun prepareShareAllSelectedText(): String? {
        val merged = ClipboardSmartActionRunner.mergeInSelectionOrder(orderedSelectedClips())
        if (merged.mergedCount == 0) {
            userMessage.value = UiMessage.NothingToMergeOrCopy
            return null
        }
        selectedIds.value = emptySet()
        return merged.text
    }

    private fun saveManualClip(
        content: String,
        clearSelection: Boolean,
        successMessage: UiMessage,
    ) {
        if (content.isBlank()) return
        viewModelScope.launch {
            runCatching {
                clipRepository.saveClip(content = content, source = ClipSource.MANUAL)
                if (clearSelection) selectedIds.value = emptySet()
                userMessage.value = successMessage
            }.onFailure {
                userMessage.value = UiMessage.Error("Failed to save clip")
            }
        }
    }

    private fun recordLaunch(clipId: Long, result: LaunchResult) {
        if (result is LaunchResult.Launched) markUsedDebounced(clipId)
        else userMessage.value = UiMessage.SmartActionError(result)
    }

    private fun markUsedDebounced(clipId: Long) {
        val now = timeProvider.nowMillis()
        if (lastMarkedClipId == clipId && (now - lastMarkedAtMillis) < MARK_USED_DEBOUNCE_MILLIS) return
        lastMarkedClipId = clipId
        lastMarkedAtMillis = now
        viewModelScope.launch { runCatching { clipRepository.markUsed(clipId) } }
    }

    companion object {
        const val KEY_SEARCH_QUERY = "search_query"
        const val DEBOUNCE_MILLIS = 250L
        const val TICKER_INTERVAL_MILLIS = 60_000L
        const val MARK_USED_DEBOUNCE_MILLIS = 5_000L
        private const val SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
    }
}

private sealed interface SmartActionOutcome {
    data class Message(val message: UiMessage) : SmartActionOutcome
    data object CopiedAndMarkUsed : SmartActionOutcome
    data class Launched(val result: LaunchResult) : SmartActionOutcome
    data class NeedUpiConfirm(val pending: PendingUpi) : SmartActionOutcome
    data class NeedLookalikeConfirm(val pending: PendingLookalike) : SmartActionOutcome
}

private object ClipboardSmartActionRunner {

    fun dispatch(
        clipId: Long,
        action: SmartAction,
        settings: ToolsSettings,
        launcher: SmartActionLauncher,
        clipboardHelper: ClipboardHelper?,
    ): SmartActionOutcome = when (action.type) {
        SmartActionType.OPEN_LINK, SmartActionType.TRACK_UPS ->
            resolveOpenUrlOutcome(clipId, action, settings, launcher)
        SmartActionType.COPY_CLEAN_LINK -> {
            clipboardHelper?.copy(action.target, isSensitive = false)
            SmartActionOutcome.CopiedAndMarkUsed
        }
        SmartActionType.UPI_PAY -> {
            val info = SmartActions.parseUpiPaymentInfo(action.target)
            if (info == null) {
                SmartActionOutcome.Message(
                    UiMessage.SmartActionError(LaunchResult.Rejected(RejectionReason.INVALID_TARGET)),
                )
            } else {
                SmartActionOutcome.NeedUpiConfirm(PendingUpi(clipId = clipId, info = info))
            }
        }
        SmartActionType.DIAL -> SmartActionOutcome.Launched(launcher.dial(action.target))
        SmartActionType.SEND_SMS -> SmartActionOutcome.Launched(launcher.sendSms(action.target))
        SmartActionType.SEND_EMAIL -> SmartActionOutcome.Launched(launcher.sendEmail(action.target))
        SmartActionType.OPEN_COORDINATES, SmartActionType.SEARCH_MAPS -> {
            SmartActionOutcome.Launched(launcher.openMaps(action.target))
        }
    }

    private fun resolveOpenUrlOutcome(
        clipId: Long,
        action: SmartAction,
        settings: ToolsSettings,
        launcher: SmartActionLauncher,
    ): SmartActionOutcome {
        val normalized = UrlTools.normalizeForOpen(action.target) ?: return SmartActionOutcome.Message(
            UiMessage.SmartActionError(LaunchResult.Rejected(RejectionReason.UNSUPPORTED_SCHEME)),
        )
        val finalUrl = if (action.type == SmartActionType.OPEN_LINK && settings.stripTrackingOnOpen) {
            UrlTools.removeTrackingParams(normalized)
        } else {
            normalized
        }
        val assessment = UrlTools.assessUrl(finalUrl)
        return if (settings.warnLookalikeLinks && assessment.risks.isNotEmpty()) {
            SmartActionOutcome.NeedLookalikeConfirm(PendingLookalike(clipId = clipId, assessment = assessment))
        } else {
            SmartActionOutcome.Launched(launcher.openUrl(finalUrl))
        }
    }

    fun mergeInSelectionOrder(clips: List<Clip>): MergeResult = MergeUtils.mergeClips(
        clips = clips,
        config = MergeConfig(
            order = MergeOrder.SELECTION_ORDER,
            separator = MergeSeparator.NEWLINE,
            trimEach = false,
            removeDuplicates = false,
        ),
    )
}

