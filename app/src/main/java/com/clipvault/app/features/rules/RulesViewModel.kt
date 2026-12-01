package com.clipvault.app.features.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.ClassificationResult
import com.clipvault.app.features.clips.ClipClassifier
import com.clipvault.app.features.clips.SensitivityHint
import com.clipvault.app.features.folders.Folder
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Built-in rule templates that the user can opt in to with a single tap.
 */
enum class RulePreset {
    SKIP_RESET_LINKS,
    MASK_FINANCIAL_SENSITIVE,
    EXPIRE_TRACKING_7D,
    FINANCE_UPI_IFSC,
}

/**
 * Ephemeral result of testing current rules against a sample snippet in memory.
 */
data class RuleTestResult(
    val outcome: RuleOutcome,
    val classification: ClassificationResult,
    val effectiveSensitive: Boolean,
    val effectiveExpireDurationMillis: Long?,
    val matchedRuleNames: List<String>,
)

/**
 * Combined UI state for Clip Rules, Excluded Apps, and OTP Auto-Expiry screens.
 */
data class RulesUiState(
    val rules: List<ClipRule> = emptyList(),
    val rulesParseError: Boolean = false,
    val clipsFolders: List<Folder> = emptyList(),
    val clipFolderNamesById: Map<Long, String> = emptyMap(),
    val missingFolderRuleIds: Set<String> = emptySet(),
    val excludedPackages: Set<String> = emptySet(),
    val hideClipsInExcludedApps: Boolean = true,
    val otpExpiry: OtpExpiry = OtpExpiry.MIN_10,
    val isLoadingApps: Boolean = false,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val suggestedInstalledApps: List<InstalledAppInfo> = emptyList(),
    val packageInput: String = "",
    val packageInputError: PackageValidationError? = null,
    val testSampleText: String = "",
    val testSource: ClipSource = ClipSource.KEYBOARD,
    val testResult: RuleTestResult? = null,
    val editingRule: ClipRule? = null,
    val isEditorOpen: Boolean = false,
    val isLimitReached: Boolean = false,
    val isExcludedLimitReached: Boolean = false,
)

/**
 * One-off UI events for Clip Rules and Excluded Apps screens.
 */
sealed interface RulesUiEvent {
    data class ShowMessage(val message: String) : RulesUiEvent
    data class ShowUndoDeleteRule(val ruleName: String) : RulesUiEvent
    data class ShowUndoRemovePackage(val packageName: String) : RulesUiEvent
}

@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList")
class RulesViewModel @Inject constructor(
    private val capturePreferences: CapturePreferences,
    private val folderRepository: FolderRepository,
    private val classifier: ClipClassifier,
    private val packageSource: PackageSource,
) : ViewModel() {

    private val _testSampleText = MutableStateFlow("")
    private val _testSource = MutableStateFlow(ClipSource.KEYBOARD)
    private val _isLoadingApps = MutableStateFlow(false)
    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val _packageInput = MutableStateFlow("")
    private val _packageInputError = MutableStateFlow<PackageValidationError?>(null)
    private val _editingRule = MutableStateFlow<ClipRule?>(null)
    private val _isEditorOpen = MutableStateFlow(false)

    private val _events = MutableSharedFlow<RulesUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<RulesUiEvent> = _events.asSharedFlow()

    private var lastDeletedRule: Pair<Int, ClipRule>? = null
    private var lastRemovedPackage: String? = null
    private var appsLoadedOnce: Boolean = false

    private data class CorePrefsTuple(
        val rules: List<ClipRule>,
        val rulesParseError: Boolean,
        val clipsFolders: List<Folder>,
        val excludedPackages: Set<String>,
        val hideClipsInExcludedApps: Boolean,
        val otpExpiry: OtpExpiry,
    )

    private val corePrefsFlow = combine(
        capturePreferences.rulesStateFlow,
        capturePreferences.captureSettingsFlow,
        folderRepository.observeFolders(FolderScope.CLIPS),
    ) { rulesState, settings, folders ->
        CorePrefsTuple(
            rules = rulesState.rules,
            rulesParseError = rulesState.rulesParseError,
            clipsFolders = folders,
            excludedPackages = settings.excludedPackages,
            hideClipsInExcludedApps = settings.hideClipsInExcludedApps,
            otpExpiry = settings.otpExpiry,
        )
    }

    private val appPickerFlow = combine(
        _isLoadingApps,
        _installedApps,
        _packageInput,
        _packageInputError,
    ) { loading, apps, input, inputError ->
        AppPickerTuple(loading, apps, input, inputError)
    }

    private data class AppPickerTuple(
        val isLoadingApps: Boolean,
        val installedApps: List<InstalledAppInfo>,
        val packageInput: String,
        val packageInputError: PackageValidationError?,
    )

    private val testAndEditorFlow = combine(
        _testSampleText,
        _testSource,
        _editingRule,
        _isEditorOpen,
    ) { sampleText, source, editing, editorOpen ->
        TestAndEditorTuple(sampleText, source, editing, editorOpen)
    }

    private data class TestAndEditorTuple(
        val sampleText: String,
        val source: ClipSource,
        val editingRule: ClipRule?,
        val isEditorOpen: Boolean,
    )

    val uiState: StateFlow<RulesUiState> = combine(
        corePrefsFlow,
        appPickerFlow,
        testAndEditorFlow,
    ) { core, picker, testEditor ->
        val folderNames = core.clipsFolders.associate { it.id to it.name }
        val validFolderIds = folderNames.keys
        val missingFolderIds = core.rules
            .filter { rule ->
                rule.actions.any { act -> act is RuleAction.MoveToFolder && act.folderId !in validFolderIds }
            }
            .map { it.id }
            .toSet()

        val testResult = evaluateDryRun(
            sampleText = testEditor.sampleText,
            source = testEditor.source,
            rules = core.rules,
            otpExpiry = core.otpExpiry,
            validFolderIds = validFolderIds,
        )

        val suggestedInstalled = ExcludedApps.filterInstalledSuggested(
            installedApps = picker.installedApps,
            alreadyExcluded = core.excludedPackages,
            selfPackageName = packageSource.selfPackageName,
        )

        RulesUiState(
            rules = core.rules,
            rulesParseError = core.rulesParseError,
            clipsFolders = core.clipsFolders,
            clipFolderNamesById = folderNames,
            missingFolderRuleIds = missingFolderIds,
            excludedPackages = core.excludedPackages,
            hideClipsInExcludedApps = core.hideClipsInExcludedApps,
            otpExpiry = core.otpExpiry,
            isLoadingApps = picker.isLoadingApps,
            installedApps = picker.installedApps,
            suggestedInstalledApps = suggestedInstalled,
            packageInput = picker.packageInput,
            packageInputError = picker.packageInputError,
            testSampleText = testEditor.sampleText,
            testSource = testEditor.source,
            testResult = testResult,
            editingRule = testEditor.editingRule,
            isEditorOpen = testEditor.isEditorOpen,
            isLimitReached = core.rules.size >= RuleValidation.MAX_RULES,
            isExcludedLimitReached = core.excludedPackages.size >= ExcludedApps.MAX_EXCLUDED_PACKAGES,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RulesUiState(),
    )

    private fun evaluateDryRun(
        sampleText: String,
        source: ClipSource,
        rules: List<ClipRule>,
        otpExpiry: OtpExpiry,
        validFolderIds: Set<Long>,
    ): RuleTestResult? {
        if (sampleText.isBlank()) return null
        val boundedText = if (sampleText.length > RuleValidation.MAX_CONTENT_ANALYSIS_LENGTH) {
            sampleText.substring(0, RuleValidation.MAX_CONTENT_ANALYSIS_LENGTH)
        } else {
            sampleText
        }
        val classification = classifier.classify(boundedText)
        val outcome = RuleEngine.evaluate(
            rules = rules,
            classification = classification,
            content = sampleText,
            context = RuleContext(source = source),
            validFolderIds = validFolderIds,
        )
        val effectiveSensitive = outcome.markSensitive ||
            (classification.sensitivity != SensitivityHint.NONE)
        val baselineOtpDuration = if (classification.expiresInMillis != null) {
            otpExpiry.durationMillis
        } else {
            null
        }
        val effectiveExpire = outcome.expireAfterMillis ?: baselineOtpDuration
        val ruleNamesById = rules.associate { it.id to it.name }
        val matchedNames = outcome.matchedRuleIds.mapNotNull { ruleNamesById[it] }
        return RuleTestResult(
            outcome = outcome,
            classification = classification,
            effectiveSensitive = effectiveSensitive,
            effectiveExpireDurationMillis = effectiveExpire,
            matchedRuleNames = matchedNames,
        )
    }

    fun onTestSampleTextChanged(text: String) {
        _testSampleText.value = text
    }

    fun onTestSourceChanged(source: ClipSource) {
        _testSource.value = source
    }

    fun clearTestSample() {
        _testSampleText.value = ""
    }

    fun openCreateRule() {
        if (uiState.value.rules.size >= RuleValidation.MAX_RULES) {
            _events.tryEmit(RulesUiEvent.ShowMessage("Maximum ${RuleValidation.MAX_RULES} rules reached"))
            return
        }
        _editingRule.value = null
        _isEditorOpen.value = true
    }

    fun openEditRule(rule: ClipRule) {
        _editingRule.value = rule
        _isEditorOpen.value = true
    }

    fun dismissRuleEditor() {
        _isEditorOpen.value = false
        _editingRule.value = null
    }

    fun saveRule(rule: ClipRule) {
        viewModelScope.launch {
            val current = capturePreferences.rulesStateFlow.first().rules
            val isNew = current.none { it.id == rule.id }
            val errors = RuleValidation.validateRule(
                rule = rule,
                existingRuleCount = if (isNew) current.size else null,
            )
            if (errors.isNotEmpty()) {
                _events.tryEmit(RulesUiEvent.ShowMessage("Rule contains invalid settings"))
                return@launch
            }
            val updated = if (isNew) {
                current + rule
            } else {
                current.map { if (it.id == rule.id) rule else it }
            }
            capturePreferences.setRules(updated).fold(
                onSuccess = {
                    _isEditorOpen.value = false
                    _editingRule.value = null
                },
                onFailure = { error ->
                    val message = if (error is RulesStorageLimitException) {
                        "Rules storage limit (64 KB) reached"
                    } else {
                        error.message ?: "Failed to save rule"
                    }
                    _events.tryEmit(RulesUiEvent.ShowMessage(message))
                },
            )
        }
    }

    fun toggleRuleEnabled(ruleId: String) {
        viewModelScope.launch {
            val current = capturePreferences.rulesStateFlow.first().rules
            val updated = current.map { rule ->
                if (rule.id == ruleId) rule.copy(enabled = !rule.enabled) else rule
            }
            capturePreferences.setRules(updated).onFailure { error ->
                _events.tryEmit(RulesUiEvent.ShowMessage(error.message ?: "Failed to update rule"))
            }
        }
    }

    fun moveRuleUp(ruleId: String) {
        viewModelScope.launch {
            val current = capturePreferences.rulesStateFlow.first().rules.toMutableList()
            val index = current.indexOfFirst { it.id == ruleId }
            if (index > 0) {
                val item = current.removeAt(index)
                current.add(index - 1, item)
                capturePreferences.setRules(current)
            }
        }
    }

    fun moveRuleDown(ruleId: String) {
        viewModelScope.launch {
            val current = capturePreferences.rulesStateFlow.first().rules.toMutableList()
            val index = current.indexOfFirst { it.id == ruleId }
            if (index >= 0 && index < current.lastIndex) {
                val item = current.removeAt(index)
                current.add(index + 1, item)
                capturePreferences.setRules(current)
            }
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            val current = capturePreferences.rulesStateFlow.first().rules
            val index = current.indexOfFirst { it.id == ruleId }
            if (index < 0) return@launch
            val removed = current[index]
            lastDeletedRule = index to removed
            val updated = current.filterNot { it.id == ruleId }
            capturePreferences.setRules(updated).fold(
                onSuccess = {
                    _events.tryEmit(RulesUiEvent.ShowUndoDeleteRule(removed.name))
                },
                onFailure = { error ->
                    _events.tryEmit(RulesUiEvent.ShowMessage(error.message ?: "Failed to delete rule"))
                },
            )
        }
    }

    fun undoDeleteRule() {
        val deleted = lastDeletedRule ?: return
        lastDeletedRule = null
        viewModelScope.launch {
            val current = capturePreferences.rulesStateFlow.first().rules.toMutableList()
            if (current.size >= RuleValidation.MAX_RULES) {
                _events.tryEmit(RulesUiEvent.ShowMessage("Maximum ${RuleValidation.MAX_RULES} rules reached"))
                return@launch
            }
            val insertIndex = deleted.first.coerceIn(0, current.size)
            current.add(insertIndex, deleted.second)
            capturePreferences.setRules(current)
        }
    }

    fun resetCorruptedRules() {
        viewModelScope.launch {
            capturePreferences.resetRules()
            _events.tryEmit(RulesUiEvent.ShowMessage("Rules reset"))
        }
    }

    fun applyPreset(preset: RulePreset) {
        viewModelScope.launch {
            val current = capturePreferences.rulesStateFlow.first().rules
            if (current.size >= RuleValidation.MAX_RULES) {
                _events.tryEmit(RulesUiEvent.ShowMessage("Maximum ${RuleValidation.MAX_RULES} rules reached"))
                return@launch
            }
            val newRule = buildPresetRule(preset) ?: return@launch
            capturePreferences.setRules(current + newRule).fold(
                onSuccess = {
                    _events.tryEmit(RulesUiEvent.ShowMessage("Added rule \"${newRule.name}\""))
                },
                onFailure = { error ->
                    _events.tryEmit(RulesUiEvent.ShowMessage(error.message ?: "Failed to add preset rule"))
                },
            )
        }
    }

    private suspend fun buildPresetRule(preset: RulePreset): ClipRule? {
        return when (preset) {
            RulePreset.SKIP_RESET_LINKS -> ClipRule(
                name = "Skip password-reset links",
                conditions = listOf(
                    RuleCondition.TypeIs(setOf(ClipType.URL)),
                    RuleCondition.Contains("reset", ignoreCase = true),
                ),
                actions = listOf(RuleAction.DontSave),
            )
            RulePreset.MASK_FINANCIAL_SENSITIVE -> ClipRule(
                name = "Mask payment & ID numbers",
                conditions = listOf(
                    RuleCondition.SensitivityIs(
                        setOf(
                            SensitivityHint.POSSIBLE_CARD,
                            SensitivityHint.POSSIBLE_AADHAAR,
                            SensitivityHint.POSSIBLE_PAN,
                        ),
                    ),
                ),
                actions = listOf(RuleAction.MarkSensitive),
            )
            RulePreset.EXPIRE_TRACKING_7D -> ClipRule(
                name = "Expire tracking numbers after 7d",
                conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.TRACKING))),
                actions = listOf(RuleAction.ExpireAfter(SEVEN_DAYS_MILLIS)),
            )
            RulePreset.FINANCE_UPI_IFSC -> {
                val folders = folderRepository.observeFolders(FolderScope.CLIPS).first()
                val financeFolder = folders.firstOrNull {
                    it.name.equals(FINANCE_FOLDER_NAME, ignoreCase = true)
                } ?: folderRepository.createFolder(
                    scope = FolderScope.CLIPS,
                    name = FINANCE_FOLDER_NAME,
                    iconKey = "wallet",
                    colorHex = "#43A047",
                ).getOrElse { error ->
                    _events.tryEmit(RulesUiEvent.ShowMessage(error.message ?: "Could not create Finance folder"))
                    return null
                }
                ClipRule(
                    name = "Move UPI & IFSC to Finance",
                    conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.UPI, ClipType.IFSC))),
                    actions = listOf(RuleAction.MoveToFolder(financeFolder.id)),
                )
            }
        }
    }

    fun setOtpExpiry(expiry: OtpExpiry) {
        viewModelScope.launch {
            capturePreferences.setOtpExpiry(expiry)
        }
    }

    fun setHideClipsInExcludedApps(hide: Boolean) {
        viewModelScope.launch {
            capturePreferences.setHideClipsInExcludedApps(hide)
        }
    }

    fun loadInstalledAppsIfNeeded() {
        if (appsLoadedOnce || _isLoadingApps.value) return
        refreshInstalledApps()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            try {
                _installedApps.value = packageSource.getInstalledLauncherApps()
                appsLoadedOnce = true
            } finally {
                _isLoadingApps.value = false
            }
        }
    }

    fun onPackageInputChange(value: String) {
        _packageInput.value = value
        _packageInputError.value = null
    }

    fun addManualPackageInput() {
        val raw = _packageInput.value
        val currentExcluded = uiState.value.excludedPackages
        val error = ExcludedApps.validatePackageInput(
            rawInput = raw,
            existingExcluded = currentExcluded,
            selfPackageName = packageSource.selfPackageName,
        )
        if (error != null) {
            _packageInputError.value = error
            return
        }
        viewModelScope.launch {
            capturePreferences.addExcludedPackage(raw.trim()).fold(
                onSuccess = {
                    _packageInput.value = ""
                    _packageInputError.value = null
                },
                onFailure = {
                    _events.tryEmit(RulesUiEvent.ShowMessage("Could not add package"))
                },
            )
        }
    }

    fun addExcludedPackage(packageName: String) {
        val currentExcluded = uiState.value.excludedPackages
        val error = ExcludedApps.validatePackageInput(
            rawInput = packageName,
            existingExcluded = currentExcluded,
            selfPackageName = packageSource.selfPackageName,
        )
        if (error != null) {
            val msg = when (error) {
                PackageValidationError.SELF_EXCLUDED -> "ClipVault cannot be added to excluded apps"
                PackageValidationError.LIMIT_REACHED ->
                    "Maximum ${ExcludedApps.MAX_EXCLUDED_PACKAGES} excluded apps reached"
                PackageValidationError.ALREADY_EXCLUDED -> "App is already excluded"
                else -> "Invalid package name"
            }
            _events.tryEmit(RulesUiEvent.ShowMessage(msg))
            return
        }
        viewModelScope.launch {
            capturePreferences.addExcludedPackage(packageName.trim())
        }
    }

    fun removeExcludedPackage(packageName: String) {
        lastRemovedPackage = packageName
        viewModelScope.launch {
            capturePreferences.removeExcludedPackage(packageName)
            _events.tryEmit(RulesUiEvent.ShowUndoRemovePackage(packageName))
        }
    }

    fun undoRemoveExcludedPackage() {
        val pkg = lastRemovedPackage ?: return
        lastRemovedPackage = null
        viewModelScope.launch {
            capturePreferences.addExcludedPackage(pkg)
        }
    }

    override fun onCleared() {
        _testSampleText.value = ""
        super.onCleared()
    }

    private companion object {
        const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L
        const val FINANCE_FOLDER_NAME = "Finance"
    }
}
