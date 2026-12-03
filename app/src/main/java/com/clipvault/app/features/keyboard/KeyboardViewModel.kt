package com.clipvault.app.features.keyboard

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.clipvault.app.features.templates.ChoiceVariable
import com.clipvault.app.features.templates.ParsedTemplate
import com.clipvault.app.features.templates.RenderContext
import com.clipvault.app.features.templates.Template
import com.clipvault.app.features.templates.TemplateEngine
import com.clipvault.app.features.templates.TemplateRepository
import com.clipvault.app.features.templates.TextVariable
import com.clipvault.app.features.templates.UseTemplateActivity
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.KeyboardPreferences
import com.clipvault.app.data.local.TemplatePreferences
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.tools.TextTool
import com.clipvault.app.features.tools.ToolResult
import com.clipvault.app.features.tools.ToolsConstants
import com.clipvault.app.features.tools.ToolsEngine
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpConstants
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.totp.TotpSecretHandle
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel managing clipboard keyboard state, tab navigation, filtering, and paste operations.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList")
class KeyboardViewModel @Inject constructor(
    private val clipRepository: ClipRepository,
    private val keyboardPreferences: KeyboardPreferences,
    private val keyboardStateHolder: KeyboardStateHolder,
    private val timeProvider: TimeProvider,
    private val captureCoordinator: CaptureCoordinator? = null,
    private val capturePreferences: CapturePreferences? = null,
    private val databaseProvider: DatabaseProvider? = null,
    private val lockManager: LockManager? = null,
    private val vaultRepository: VaultRepository? = null,
    private val templateRepository: TemplateRepository? = null,
    private val folderRepository: FolderRepository? = null,
    private val toolsEngine: ToolsEngine = ToolsEngine(),
    private val totpEngine: TotpEngine = TotpEngine(timeProvider),
    private val templatePreferences: TemplatePreferences? = null,
) : ViewModel() {

    val keyboardTimeProvider: TimeProvider get() = timeProvider

    val typingStateMachine = KeyboardTypingStateMachine(timeProvider = { timeProvider.nowMillis() })

    private val selectedTab = MutableStateFlow(KeyboardTab.CLIPS)
    private val filter = MutableStateFlow(KeyboardFilter.RECENT)
    private val sensitiveConfirmClipId = MutableStateFlow<Long?>(null)
    private val selectedClipFolderId = MutableStateFlow<Long?>(null)
    private val selectedToolsClipId = MutableStateFlow<Long?>(null)
    private val selectedQuickTool = MutableStateFlow(TextTool.KEYBOARD_QUICK_TOOLS.first())
    private val isKeyboardVisible = MutableStateFlow(false)
    private val shiftState = MutableStateFlow(ShiftState.OFF)
    private val layerState = MutableStateFlow(LayerState.LETTERS)
    private val isPanelExpanded = MutableStateFlow(false)

    private val vaultFilter = MutableStateFlow(KeyboardVaultFilter.ALL)
    private val expandedEntryId = MutableStateFlow<Long?>(null)
    private val decryptedActionEntry = MutableStateFlow<VaultEntry?>(null)
    private val isDecryptingEntry = MutableStateFlow(false)
    private val expandedTotpConfig = MutableStateFlow<TotpConfig?>(null)
    private var expandedTotpHandle: TotpSecretHandle? = null
    private var vaultAccessedInSession: Boolean = false

    private val selectedTemplateForChoice = MutableStateFlow<Template?>(null)
    private val selectedChoiceValues = MutableStateFlow<Map<String, String>>(emptyMap())
    private val templateFormState = MutableStateFlow<InlineTemplateFormState?>(null)

    private val captureFeedbackState = MutableStateFlow<CaptureFeedback?>(null)
    private var feedbackDismissJob: Job? = null

    init {
        captureCoordinator?.let { coordinator ->
            viewModelScope.launch {
                coordinator.captureEvents.collect { event ->
                    val showIndicator = capturePreferences?.captureSettingsFlow?.first()?.showSavedIndicator ?: true
                    if (showIndicator) {
                        when (event) {
                            is CaptureEvent.Saved -> showFeedback(CaptureFeedback.SAVED)
                            is CaptureEvent.Merged -> showFeedback(CaptureFeedback.UPDATED)
                            is CaptureEvent.Skipped -> { /* Do not show feedback */ }
                        }
                    }
                }
            }
        }

        lockManager?.let { manager ->
            viewModelScope.launch {
                manager.state.collect { state ->
                    if (state !is LockState.Unlocked) {
                        clearExpandedVaultEntry()
                    }
                }
            }
        }
    }

    private fun showFeedback(feedback: CaptureFeedback) {
        feedbackDismissJob?.cancel()
        captureFeedbackState.value = feedback
        feedbackDismissJob = viewModelScope.launch {
            delay(FEEDBACK_DURATION_MILLIS)
            captureFeedbackState.value = null
        }
    }

    private val keyboardSettingsState = keyboardPreferences.keyboardSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = com.clipvault.app.data.local.KeyboardSettings(),
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val activeClipsFlow = combine(
        isKeyboardVisible,
        keyboardStateHolder.contextState,
    ) { visible, context ->
        Pair(visible, context)
    }.distinctUntilChanged()
        .flatMapLatest { (visible, context) ->
            if (!visible || context.isPasswordField) {
                flowOf(emptyList())
            } else {
                clipRepository.observeActive()
            }
        }

    private val clipFoldersFlow = isKeyboardVisible.flatMapLatest { visible ->
        if (visible && folderRepository != null) {
            folderRepository.observeFolders(FolderScope.CLIPS).map { it.take(8) }
        } else {
            flowOf(emptyList())
        }
    }

    private val rankedClipsFlow = combine(
        activeClipsFlow,
        filter,
        keyboardStateHolder.contextState,
        selectedClipFolderId,
    ) { allActiveClips, currentFilter, context, folderId ->
        rankFilteredKeyboardClips(
            allActiveClips = allActiveClips,
            currentFilter = currentFilter,
            context = context,
            folderId = folderId,
            now = timeProvider.nowMillis(),
            limit = MAX_KEYBOARD_CLIPS,
        )
    }

    private val tabAndClipsFlow = combine(
        selectedTab,
        filter,
        rankedClipsFlow,
        sensitiveConfirmClipId,
    ) { tab, currentFilter, processedClips, sensitiveId ->
        TabAndClips(tab, currentFilter, processedClips, sensitiveId)
    }

    private val typingFlow = combine(
        shiftState,
        layerState,
        isPanelExpanded,
    ) { shift, layer, expanded ->
        TypingState(shift, layer, expanded)
    }

    private val contextAndSettingsFlow = combine(
        keyboardStateHolder.contextState,
        keyboardSettingsState,
        isKeyboardVisible,
    ) { context, settings, visible ->
        Triple(context, settings, visible)
    }

    private val storageReadyFlow = databaseProvider?.state?.map { it is DatabaseState.Ready }
        ?: flowOf(true)

    private val vaultLockStateFlow = lockManager?.state ?: flowOf(LockState.Locked)

    private val captureAndStorageFlow = combine(
        captureFeedbackState,
        capturePreferences?.captureSettingsFlow ?: flowOf(com.clipvault.app.data.local.CaptureSettings()),
        storageReadyFlow,
    ) { feedback, captureSettings, isStorageReady ->
        Triple(feedback, captureSettings, isStorageReady)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val rawVaultSummariesFlow = combine(
        isKeyboardVisible,
        vaultLockStateFlow,
    ) { visible, lockState ->
        visible && lockState is LockState.Unlocked
    }.distinctUntilChanged()
        .flatMapLatest { shouldObserve ->
            if (shouldObserve && vaultRepository != null) {
                vaultRepository.observeSummaries()
            } else {
                flowOf(VaultResult.Success(emptyList()))
            }
        }

    private val rankedVaultSummariesFlow = combine(
        rawVaultSummariesFlow,
        vaultFilter,
        keyboardStateHolder.contextState,
    ) { result, currentFilter, context ->
        rankKeyboardVaultSummaries(result, context.sourcePackage, currentFilter)
    }

    private val vaultSelectionFlow = combine(
        expandedEntryId,
        decryptedActionEntry,
        isDecryptingEntry,
        expandedTotpConfig,
    ) { expandedId, decrypted, isDecrypting, totpConfig ->
        QuadrupleVaultSelection(expandedId, decrypted, isDecrypting, totpConfig)
    }

    private val vaultStateFlow = combine(
        vaultFilter,
        rankedVaultSummariesFlow,
        vaultSelectionFlow,
    ) { currentFilter, summaries, selection ->
        VaultState(
            filter = currentFilter,
            summaries = summaries,
            expandedId = selection.expandedId,
            decryptedEntry = selection.decryptedEntry,
            isDecrypting = selection.isDecrypting,
            totpConfig = selection.totpConfig,
        )
    }

    private val mainKeyboardFlow = combine(
        tabAndClipsFlow,
        contextAndSettingsFlow,
        typingFlow,
        captureAndStorageFlow,
        vaultLockStateFlow,
    ) { tabAndClips, contextTuple, typingTuple, captureTuple, lockState ->
        MainKeyboardState(tabAndClips, contextTuple, typingTuple, captureTuple, lockState)
    }

    private val templatesFlow = isKeyboardVisible.flatMapLatest { visible ->
        if (visible && templateRepository != null) {
            templateRepository.observeRecentTemplates(30)
        } else {
            flowOf(emptyList())
        }
    }

    private val templateStateFlow = combine(
        templatesFlow,
        selectedTemplateForChoice,
        selectedChoiceValues,
        templateFormState,
    ) { templates, choiceTemplate, choiceValues, form ->
        TemplateKeyboardState(templates, choiceTemplate, choiceValues, form)
    }

    private val clipFolderStateFlow = combine(
        clipFoldersFlow,
        selectedClipFolderId,
    ) { folders, selectedId ->
        ClipFolderState(folders, selectedId)
    }

    private val toolsKeyboardStateFlow = combine(
        activeClipsFlow,
        selectedToolsClipId,
        selectedQuickTool,
    ) { allActive, selectedId, tool ->
        ToolsKeyboardState(
            recentClips = selectEligibleToolsClips(allActive, timeProvider.nowMillis()),
            selectedClipId = selectedId,
            quickTool = tool,
        )
    }

    val uiState: StateFlow<KeyboardUiState> = combine(
        mainKeyboardFlow,
        vaultStateFlow,
        templateStateFlow,
        clipFolderStateFlow,
        toolsKeyboardStateFlow,
    ) { main, vault, templateState, folderState, toolsState ->
        assembleKeyboardUiState(
            main = main,
            vault = vault,
            templateState = templateState,
            folderState = folderState,
            toolsState = toolsState,
            toolsEngine = toolsEngine,
            nowMillis = timeProvider.nowMillis(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = KeyboardUiState(),
    )

    fun onTabSelected(tab: KeyboardTab) {
        selectedTab.value = tab
        sensitiveConfirmClipId.value = null
        selectedClipFolderId.value = null
        if (tab == KeyboardTab.VAULT && lockManager?.state?.value is LockState.Unlocked) {
            vaultAccessedInSession = true
        }
    }

    fun onFilterSelected(selected: KeyboardFilter) {
        filter.value = selected
        sensitiveConfirmClipId.value = null
    }

    fun onClipFolderSelected(folderId: Long?) {
        selectedClipFolderId.value = if (selectedClipFolderId.value == folderId) null else folderId
        sensitiveConfirmClipId.value = null
    }

    fun onClipTapped(clip: Clip, commitAction: (String) -> Unit) {
        if (clip.isSensitive) {
            sensitiveConfirmClipId.value = clip.id
        } else {
            commitAction(clip.content)
            viewModelScope.launch {
                clipRepository.markUsed(clip.id)
            }
        }
    }

    fun onConfirmSensitivePaste(clip: Clip, commitAction: (String) -> Unit) {
        sensitiveConfirmClipId.value = null
        commitAction(clip.content)
        viewModelScope.launch {
            clipRepository.markUsed(clip.id)
        }
    }

    fun onDismissSensitiveConfirm() {
        sensitiveConfirmClipId.value = null
    }

    fun onPinToggled(clip: Clip) {
        viewModelScope.launch {
            clipRepository.setPinned(clip.id, !clip.isPinned)
        }
    }

    fun onFavoriteToggled(clip: Clip) {
        viewModelScope.launch {
            clipRepository.setFavorite(clip.id, !clip.isFavorite)
        }
    }

    fun onKeyboardVisibilityChanged(visible: Boolean) {
        isKeyboardVisible.value = visible
        if (!visible) {
            sensitiveConfirmClipId.value = null
            clearExpandedVaultEntry()
            selectedToolsClipId.value = null
            selectedQuickTool.value = TextTool.KEYBOARD_QUICK_TOOLS.first()
            if (vaultAccessedInSession) {
                lockManager?.lock()
                vaultAccessedInSession = false
            }
        }
    }

    fun onVaultFilterSelected(selected: KeyboardVaultFilter) {
        vaultFilter.value = selected
        lockManager?.onUserInteraction()
    }

    fun onVaultEntryTapped(entryId: Long) {
        lockManager?.onUserInteraction()
        if (lockManager?.state?.value is LockState.Unlocked) {
            vaultAccessedInSession = true
        }
        if (expandedEntryId.value == entryId) {
            clearExpandedVaultEntry()
            return
        }

        clearExpandedVaultEntry()
        expandedEntryId.value = entryId
        val repo = vaultRepository ?: return
        isDecryptingEntry.value = true
        viewModelScope.launch {
            try {
                val result = repo.getEntry(entryId)
                if (result is VaultResult.Success && expandedEntryId.value == entryId) {
                    val loginPayload = result.data.payload as? LoginPayload
                    val secret = loginPayload?.totpSecret?.takeIf { it.isNotBlank() }
                    val config = loginPayload?.totpConfig ?: TotpConfig()
                    val openedHandle = secret?.let { totpEngine.openHandle(it, config).getOrNull() }
                    expandedTotpHandle?.close()
                    expandedTotpHandle = openedHandle
                    expandedTotpConfig.value = if (openedHandle != null) config else null
                    decryptedActionEntry.value = result.data
                }
            } finally {
                if (expandedEntryId.value == entryId) {
                    isDecryptingEntry.value = false
                }
            }
        }
    }

    fun onVaultActionClicked(textToCommit: String, entryId: Long, commitAction: (String) -> Unit) {
        lockManager?.onUserInteraction()
        commitAction(textToCommit)
        viewModelScope.launch {
            vaultRepository?.getEntry(entryId, markUsed = true)
        }
    }

    fun onVaultTotpClicked(entryId: Long, commitAction: (String) -> Unit) {
        lockManager?.onUserInteraction()
        if (expandedEntryId.value != entryId) return
        val handle = expandedTotpHandle ?: return
        val selection = totpEngine.generateForKeyboard(handle, timeProvider.nowMillis()).getOrNull() ?: return
        commitAction(selection.codeToCommit)
        viewModelScope.launch {
            vaultRepository?.getEntry(entryId, markUsed = true)
        }
    }

    fun onCollapseVaultEntry() {
        clearExpandedVaultEntry()
    }

    private fun clearExpandedVaultEntry() {
        expandedTotpHandle?.close()
        expandedTotpHandle = null
        expandedTotpConfig.value = null
        expandedEntryId.value = null
        decryptedActionEntry.value = null
        isDecryptingEntry.value = false
    }

    override fun onCleared() {
        super.onCleared()
        clearExpandedVaultEntry()
    }

    fun onShiftTap() {
        typingStateMachine.onShiftTapped()
        shiftState.value = typingStateMachine.shiftState
    }

    fun onLayerSwitch(label: String) {
        typingStateMachine.onLayerSwitchTapped(label)
        layerState.value = typingStateMachine.layerState
    }

    fun onCharacterTyped(char: String, commitAction: (String) -> Unit) {
        typingStateMachine.onCharacterCommitted()
        shiftState.value = typingStateMachine.shiftState
        val form = templateFormState.value
        val currentVar = form?.currentVariable
        if (form != null && currentVar is TextVariable) {
            val prev = form.values[currentVar.name].orEmpty()
            templateFormState.value = form.copy(values = form.values + (currentVar.name to (prev + char)))
            return
        }
        commitAction(char)
    }

    fun onSpace(
        doubleSpacePeriodEnabled: Boolean,
        commitAction: () -> Unit,
        replaceWithPeriodAction: () -> Unit,
    ) {
        val form = templateFormState.value
        val currentVar = form?.currentVariable
        if (form != null && currentVar is TextVariable) {
            typingStateMachine.onOtherAction()
            val prev = form.values[currentVar.name].orEmpty()
            templateFormState.value = form.copy(values = form.values + (currentVar.name to "$prev "))
            return
        }
        typingStateMachine.onSpace(
            doubleSpaceEnabled = doubleSpacePeriodEnabled,
            onCommitPeriodSpace = replaceWithPeriodAction,
            onCommitSpace = commitAction,
        )
        shiftState.value = typingStateMachine.shiftState
    }

    fun onBackspace(deleteBackwardAction: () -> Unit) {
        typingStateMachine.onOtherAction()
        val form = templateFormState.value
        val currentVar = form?.currentVariable
        if (form != null && currentVar is TextVariable) {
            val prev = form.values[currentVar.name].orEmpty()
            if (prev.isNotEmpty()) {
                templateFormState.value = form.copy(
                    values = form.values + (currentVar.name to prev.dropLast(1)),
                )
            }
            return
        }
        deleteBackwardAction()
    }

    fun onEnter(
        sendEnterAction: () -> Unit,
        commitText: (String, Int) -> Unit,
    ) {
        if (templateFormState.value != null) {
            onTemplateFormNextOrInsert(commitText)
        } else {
            sendEnterAction()
        }
    }

    fun togglePanelExpanded() {
        isPanelExpanded.value = !isPanelExpanded.value
    }

    fun setPanelExpanded(expanded: Boolean) {
        isPanelExpanded.value = expanded
    }

    fun updateInputContext(context: KeyboardInputContext, capsProvider: CursorCapsProvider? = null) {
        if (context.isNumberField || context.isPhoneField) {
            typingStateMachine.setNumericLayer(true)
        } else if (typingStateMachine.layerState == LayerState.NUMERIC) {
            typingStateMachine.setNumericLayer(false)
        }
        layerState.value = typingStateMachine.layerState

        val settings = keyboardSettingsState.value
        typingStateMachine.evaluateAutoCaps(
            capsProvider = capsProvider,
            inputContext = context,
            autoCapEnabled = settings.autoCapitalizeEnabled,
        )
        shiftState.value = typingStateMachine.shiftState
    }

    fun updateAutoCaps(capsProvider: CursorCapsProvider?) {
        val settings = keyboardSettingsState.value
        val context = keyboardStateHolder.contextState.value
        typingStateMachine.evaluateAutoCaps(
            capsProvider = capsProvider,
            inputContext = context,
            autoCapEnabled = settings.autoCapitalizeEnabled,
        )
        shiftState.value = typingStateMachine.shiftState
    }

    fun resetSession() {
        selectedTab.value = KeyboardTab.CLIPS
        filter.value = KeyboardFilter.RECENT
        sensitiveConfirmClipId.value = null
        isPanelExpanded.value = false
        clearExpandedVaultEntry()
        typingStateMachine.resetSession()
        shiftState.value = typingStateMachine.shiftState
        layerState.value = typingStateMachine.layerState
        selectedTemplateForChoice.value = null
        selectedChoiceValues.value = emptyMap()
        templateFormState.value = null
        selectedToolsClipId.value = null
        selectedQuickTool.value = TextTool.KEYBOARD_QUICK_TOOLS.first()
    }

    fun onToolsClipSelected(clipId: Long) {
        selectedToolsClipId.value = clipId
    }

    fun onQuickToolSelected(tool: TextTool) {
        selectedQuickTool.value = tool
    }

    fun onPasteToolsResult(commitAction: (String) -> Unit) {
        val state = uiState.value
        if (state.inputContext.isPasswordField || state.isExcludedAppHidden) return
        val success = state.toolsResult as? ToolResult.Success ?: return
        if (success.output.isEmpty() || success.output.length > ToolsConstants.MAX_KEYBOARD_PASTE_LENGTH) return
        commitAction(success.output)
        state.selectedToolsClipId?.let { clipId ->
            viewModelScope.launch {
                clipRepository.markUsed(clipId)
            }
        }
    }

    fun onTemplateClicked(
        template: Template,
        @Suppress("UNUSED_PARAMETER") context: Context,
        commitText: (String, Int) -> Unit,
    ) {
        val inputContext = keyboardStateHolder.contextState.value
        if (inputContext.isPasswordField) return

        val parsed = TemplateEngine.parse(template.body)
        when {
            parsed.hasTextVariables -> {
                viewModelScope.launch {
                    val saved = templatePreferences?.getSavedValues(template.id).orEmpty()
                    val initial = buildMap {
                        for (v in parsed.variables) {
                            val remembered = saved[v.name]
                            when (v) {
                                is TextVariable -> {
                                    val value = remembered?.takeIf { it.isNotBlank() } ?: v.defaultValue.orEmpty()
                                    put(v.name, value)
                                }
                                is ChoiceVariable -> {
                                    val value = remembered?.takeIf { it in v.options } ?: v.defaultOption
                                    put(v.name, value)
                                }
                            }
                        }
                    }
                    templateFormState.value = InlineTemplateFormState(
                        template = template,
                        variables = parsed.variables,
                        currentIndex = 0,
                        values = initial,
                    )
                    isPanelExpanded.value = false
                }
            }
            parsed.hasChoiceVariables -> {
                val initial = mutableMapOf<String, String>()
                for (v in parsed.variables) {
                    if (v is ChoiceVariable) {
                        initial[v.name] = v.defaultOption
                    }
                }
                selectedChoiceValues.value = initial
                selectedTemplateForChoice.value = template
            }
            else -> {
                commitRenderedTemplate(parsed, emptyMap(), latestClipText(), commitText)
                viewModelScope.launch {
                    templateRepository?.markUsed(template.id)
                }
            }
        }
    }

    fun onTemplateFormPrev() {
        val form = templateFormState.value ?: return
        if (form.currentIndex > 0) {
            templateFormState.value = form.copy(currentIndex = form.currentIndex - 1)
        }
    }

    fun onTemplateFormChoiceSelected(option: String) {
        val form = templateFormState.value ?: return
        val currentVar = form.currentVariable as? ChoiceVariable ?: return
        templateFormState.value = form.copy(values = form.values + (currentVar.name to option))
    }

    fun onTemplateFormNextOrInsert(commitText: (String, Int) -> Unit) {
        val form = templateFormState.value ?: return
        if (!form.isLastField) {
            templateFormState.value = form.copy(currentIndex = form.currentIndex + 1)
            return
        }
        val parsed = TemplateEngine.parse(form.template.body)
        commitRenderedTemplate(parsed, form.values, latestClipText(), commitText)
        viewModelScope.launch {
            templatePreferences?.saveValues(form.template.id, form.values)
            templateRepository?.markUsed(form.template.id)
        }
        templateFormState.value = null
    }

    fun onTemplateFormCancel() {
        templateFormState.value = null
    }

    private fun latestClipText(): String? =
        uiState.value.clips.firstOrNull { !it.isSensitive }?.content

    fun onChoiceOptionSelected(variableName: String, option: String) {
        selectedChoiceValues.update { current ->
            current + (variableName to option)
        }
    }

    fun onCommitChoiceTemplate(commitText: (String, Int) -> Unit) {
        val template = selectedTemplateForChoice.value ?: return
        val parsed = TemplateEngine.parse(template.body)
        commitRenderedTemplate(parsed, selectedChoiceValues.value, latestClipText(), commitText)
        viewModelScope.launch {
            templateRepository?.markUsed(template.id)
        }
        selectedTemplateForChoice.value = null
        selectedChoiceValues.value = emptyMap()
    }

    fun onCancelChoiceTemplate() {
        selectedTemplateForChoice.value = null
        selectedChoiceValues.value = emptyMap()
    }

    companion object {
        const val MAX_KEYBOARD_CLIPS = 50
        const val FEEDBACK_DURATION_MILLIS = 1500L
    }
}

private data class TabAndClips(
    val tab: KeyboardTab,
    val filter: KeyboardFilter,
    val clips: List<Clip>,
    val sensitiveId: Long?,
)

private data class TypingState(
    val shift: ShiftState,
    val layer: LayerState,
    val expanded: Boolean,
)

private data class VaultState(
    val filter: KeyboardVaultFilter,
    val summaries: List<VaultEntrySummary>,
    val expandedId: Long?,
    val decryptedEntry: VaultEntry?,
    val isDecrypting: Boolean,
    val totpConfig: TotpConfig?,
)

private data class QuadrupleVaultSelection(
    val expandedId: Long?,
    val decryptedEntry: VaultEntry?,
    val isDecrypting: Boolean,
    val totpConfig: TotpConfig?,
)

private data class MainKeyboardState(
    val tabAndClips: TabAndClips,
    val contextTuple: Triple<KeyboardInputContext, com.clipvault.app.data.local.KeyboardSettings, Boolean>,
    val typingTuple: TypingState,
    val captureTuple: Triple<CaptureFeedback?, com.clipvault.app.data.local.CaptureSettings, Boolean>,
    val lockState: LockState,
)

private data class TemplateKeyboardState(
    val templates: List<Template>,
    val selectedForChoice: Template?,
    val choiceValues: Map<String, String>,
    val templateForm: InlineTemplateFormState?,
)

private data class ClipFolderState(
    val folders: List<com.clipvault.app.features.folders.Folder>,
    val selectedFolderId: Long?,
)

private data class ToolsKeyboardState(
    val recentClips: List<Clip>,
    val selectedClipId: Long?,
    val quickTool: TextTool,
)

private fun rankFilteredKeyboardClips(
    allActiveClips: List<Clip>,
    currentFilter: KeyboardFilter,
    context: KeyboardInputContext,
    folderId: Long?,
    now: Long,
    limit: Int,
): List<Clip> {
    val folderFiltered = if (folderId != null) {
        allActiveClips.filter { it.folderId == folderId }
    } else {
        allActiveClips
    }
    val filtered = when (currentFilter) {
        KeyboardFilter.RECENT -> folderFiltered
        KeyboardFilter.PINNED -> folderFiltered.filter { it.isPinned }
        KeyboardFilter.FAVORITES -> folderFiltered.filter { it.isFavorite }
        KeyboardFilter.OTP -> folderFiltered.filter { it.type == ClipType.OTP }
        KeyboardFilter.LINKS -> folderFiltered.filter { it.type == ClipType.URL }
    }
    return SmartOrdering.rankClipsForContext(
        clips = filtered,
        context = context,
        now = now,
    ).take(limit)
}

private fun rankKeyboardVaultSummaries(
    result: VaultResult<List<VaultEntrySummary>>,
    sourcePackage: String?,
    currentFilter: KeyboardVaultFilter,
): List<VaultEntrySummary> = when (result) {
    is VaultResult.Success -> rankVaultEntries(
        entries = result.data,
        packageName = sourcePackage,
        filter = currentFilter,
    )
    else -> emptyList()
}

private fun selectEligibleToolsClips(allActive: List<Clip>, now: Long): List<Clip> = allActive
    .filter { clip ->
        !clip.isSensitive &&
            !clip.isTrashed &&
            (clip.expiresAt == null || clip.expiresAt > now)
    }
    .sortedByDescending { it.updatedAt }
    .take(ToolsConstants.KEYBOARD_RECENT_CLIPS_COUNT)

private fun assembleKeyboardUiState(
    main: MainKeyboardState,
    vault: VaultState,
    templateState: TemplateKeyboardState,
    folderState: ClipFolderState,
    toolsState: ToolsKeyboardState,
    toolsEngine: ToolsEngine,
    nowMillis: Long,
): KeyboardUiState {
    val (context, settings, visible) = main.contextTuple
    val (shift, layer, expanded) = main.typingTuple
    val (feedback, captureSettings, isStorageReady) = main.captureTuple
    val isStorageUnavailable = !isStorageReady
    val isExcludedAppHidden = captureSettings.hideClipsInExcludedApps &&
        com.clipvault.app.features.rules.ExcludedApps.isAppExcluded(
            sourcePackage = context.sourcePackage,
            excludedPackages = captureSettings.excludedPackages,
        )
    val clipsHiddenByState = !visible || context.isPasswordField || isStorageUnavailable
    val clipsForState = if (clipsHiddenByState || isExcludedAppHidden) {
        emptyList()
    } else {
        main.tabAndClips.clips
    }

    val toolsClips = if (clipsHiddenByState || isExcludedAppHidden) {
        emptyList()
    } else {
        toolsState.recentClips
    }
    val activeToolsClip = toolsClips.firstOrNull { it.id == toolsState.selectedClipId }
        ?: toolsClips.firstOrNull()
    val toolsResult = activeToolsClip?.let { clip ->
        toolsEngine.apply(toolsState.quickTool, clip.content)
    }
    val toolsTooLong = (toolsResult as? ToolResult.Success)?.output?.length?.let { len ->
        len > ToolsConstants.MAX_KEYBOARD_PASTE_LENGTH
    } ?: false

    val isPaused = captureSettings.isPaused(nowMillis)

    return KeyboardUiState(
        selectedTab = main.tabAndClips.tab,
        filter = main.tabAndClips.filter,
        clips = clipsForState,
        inputContext = context,
        sensitiveConfirmClipId = main.tabAndClips.sensitiveId,
        keyboardSettings = settings,
        isKeyboardVisible = visible,
        shiftState = shift,
        layerState = layer,
        isPanelExpanded = expanded,
        captureFeedback = feedback,
        isCapturePaused = isPaused,
        isStorageUnavailable = isStorageUnavailable,
        isExcludedAppHidden = isExcludedAppHidden,
        vaultLockState = main.lockState,
        vaultFilter = vault.filter,
        vaultSummaries = vault.summaries,
        expandedEntryId = vault.expandedId,
        decryptedActionEntry = vault.decryptedEntry,
        isDecryptingEntry = vault.isDecrypting,
        hasExpandedTotp = vault.totpConfig != null,
        expandedTotpPeriodSeconds = vault.totpConfig?.periodSeconds ?: TotpConstants.DEFAULT_PERIOD_SECONDS,
        templates = templateState.templates,
        selectedTemplateForChoice = templateState.selectedForChoice,
        selectedChoiceValues = templateState.choiceValues,
        templateForm = templateState.templateForm,
        clipFolders = folderState.folders,
        selectedClipFolderId = folderState.selectedFolderId,
        toolsClips = toolsClips,
        selectedToolsClipId = activeToolsClip?.id,
        selectedQuickTool = toolsState.quickTool,
        toolsResult = toolsResult,
        toolsPreviewTooLong = toolsTooLong,
    )
}

private fun commitRenderedTemplate(
    parsed: ParsedTemplate,
    values: Map<String, String>,
    latestClipText: String?,
    commitText: (String, Int) -> Unit,
) {
    val rendered = TemplateEngine.render(
        parsed = parsed,
        values = values,
        context = RenderContext(getClipboardText = { latestClipText }),
    )

    val cursor = rendered.cursorOffset
    if (cursor != null && cursor in 0..rendered.text.length) {
        val before = rendered.text.substring(0, cursor)
        val after = rendered.text.substring(cursor)
        commitText(before, 1)
        commitText(after, 0)
    } else {
        commitText(rendered.text, 1)
    }
}

/**
 * Factory for creating [KeyboardViewModel] within an IME lifecycle.
 */
@Suppress("UNCHECKED_CAST", "LongParameterList")
class KeyboardViewModelFactory(
    private val clipRepository: ClipRepository,
    private val keyboardPreferences: KeyboardPreferences,
    private val keyboardStateHolder: KeyboardStateHolder,
    private val timeProvider: TimeProvider,
    private val captureCoordinator: CaptureCoordinator? = null,
    private val capturePreferences: CapturePreferences? = null,
    private val lockManager: LockManager? = null,
    private val vaultRepository: VaultRepository? = null,
    private val templateRepository: TemplateRepository? = null,
    private val folderRepository: FolderRepository? = null,
    private val templatePreferences: TemplatePreferences? = null,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return KeyboardViewModel(
            clipRepository = clipRepository,
            keyboardPreferences = keyboardPreferences,
            keyboardStateHolder = keyboardStateHolder,
            timeProvider = timeProvider,
            captureCoordinator = captureCoordinator,
            capturePreferences = capturePreferences,
            lockManager = lockManager,
            vaultRepository = vaultRepository,
            templateRepository = templateRepository,
            folderRepository = folderRepository,
            totpEngine = TotpEngine(timeProvider),
            templatePreferences = templatePreferences,
        ) as T
    }
}

