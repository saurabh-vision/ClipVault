package com.clipvault.app.features.onboarding

import android.content.Intent
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.OnboardingPreferences
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.keyboard.KeyboardStatusChecker
import com.clipvault.app.features.keyboard.KeyboardStatusObserver
import com.clipvault.app.security.VaultKeyManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel governing the multi-step beginner onboarding wizard.
 */
@HiltViewModel
@Suppress("TooManyFunctions")
class OnboardingViewModel @Inject constructor(
    private val keyboardStatusChecker: KeyboardStatusChecker,
    private val keyboardStatusObserver: KeyboardStatusObserver,
    private val onboardingPreferences: OnboardingPreferences,
    private val savedStateHandle: SavedStateHandle,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val vaultKeyManager: VaultKeyManager? = null,
    private val clipRepository: ClipRepository? = null,
) : ViewModel() {

    constructor(
        keyboardStatusChecker: KeyboardStatusChecker,
        keyboardStatusObserver: KeyboardStatusObserver,
        onboardingPreferences: OnboardingPreferences,
        savedStateHandle: SavedStateHandle,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        keyboardStatusChecker = keyboardStatusChecker,
        keyboardStatusObserver = keyboardStatusObserver,
        onboardingPreferences = onboardingPreferences,
        savedStateHandle = savedStateHandle,
        ioDispatcher = ioDispatcher,
        vaultKeyManager = null,
        clipRepository = null,
    )

    private val oemManufacturer: String = Build.MANUFACTURER.orEmpty()
    private val needsOemBatteryPrompt: Boolean = SetupStatusDetector.isAggressiveBatteryOem(oemManufacturer)
    private val displayOemName: String = SetupStatusDetector.formatOemName(oemManufacturer)
    private val wizardSteps: List<WizardStepId> = SetupStatusDetector.buildWizardSteps(needsOemBatteryPrompt)

    private val initialPage = savedStateHandle.get<Int>(KEY_CURRENT_PAGE) ?: 0
    private val pageFlow: StateFlow<Int> = savedStateHandle.getStateFlow(KEY_CURRENT_PAGE, initialPage)

    private val _keyboardStatus = MutableStateFlow(Pair(first = false, second = false))
    private val _isVaultSetUp = MutableStateFlow(false)
    private val _isChecking = MutableStateFlow(false)
    private val _isReplay = MutableStateFlow(false)
    private val _isOemBatteryDone = MutableStateFlow(false)
    private val _isOemBatterySkipped = MutableStateFlow(false)
    private val _tryItSampleTarget = MutableStateFlow<String?>(null)

    private var pollingJob: Job? = null

    private val tryItSavedFlow = combine(
        clipRepository?.observeActive() ?: flowOf(emptyList()),
        _tryItSampleTarget,
    ) { clips, sampleTarget ->
        if (sampleTarget == null) {
            false
        } else {
            clips.any { it.content.trim() == sampleTarget.trim() }
        }
    }

    private val statusBundleFlow = combine(
        _keyboardStatus,
        _isVaultSetUp,
        _isChecking,
        tryItSavedFlow,
    ) { keyboard, vaultSetUp, isChecking, tryItSaved ->
        listOf(keyboard.first, keyboard.second, vaultSetUp, isChecking, tryItSaved)
    }

    private val prefsAndOemFlow = combine(
        onboardingPreferences.onboardingStateFlow,
        _isReplay,
        _isOemBatteryDone,
        _isOemBatterySkipped,
    ) { prefState, isReplay, oemDone, oemSkipped ->
        listOf(prefState.tileConfirmed, isReplay, oemDone, oemSkipped)
    }

    val uiState: StateFlow<OnboardingUiState> = combine(
        pageFlow,
        statusBundleFlow,
        prefsAndOemFlow,
    ) { page, statusList, prefsList ->
        val enabled = statusList[0]
        val selected = statusList[1]
        val vaultSetUp = statusList[2]
        val isChecking = statusList[3]
        val tryItSaved = statusList[4]
        val tileConfirmed = prefsList[0]
        val isReplay = prefsList[1]
        val oemDone = prefsList[2]
        val oemSkipped = prefsList[3]

        OnboardingUiState(
            currentPage = page.coerceIn(0, wizardSteps.lastIndex),
            steps = wizardSteps,
            isKeyboardEnabled = enabled,
            isKeyboardSelected = selected,
            isTileConfirmed = tileConfirmed,
            isTryItSaved = tryItSaved,
            isVaultSetUp = vaultSetUp,
            isOemBatteryPromptNeeded = needsOemBatteryPrompt,
            isOemBatteryDone = oemDone,
            isOemBatterySkipped = oemSkipped,
            oemName = displayOemName,
            isChecking = isChecking,
            isReplay = isReplay,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = OnboardingUiState(
            currentPage = initialPage.coerceIn(0, wizardSteps.lastIndex),
            steps = wizardSteps,
            isOemBatteryPromptNeeded = needsOemBatteryPrompt,
            oemName = displayOemName,
        ),
    )

    init {
        refreshKeyboardStatus()
    }

    fun initReplay(isReplay: Boolean) {
        _isReplay.value = isReplay
        if (!isReplay && !savedStateHandle.contains(KEY_CURRENT_PAGE)) {
            viewModelScope.launch(ioDispatcher) {
                val enabled = keyboardStatusChecker.isEnabled()
                val selected = keyboardStatusChecker.isSelected()
                _keyboardStatus.value = Pair(enabled, selected)
                if (enabled && !selected) {
                    val resumeIdx = SetupStatusDetector.firstIncompleteRequiredStepIndex(
                        steps = wizardSteps,
                        isKeyboardEnabled = true,
                        isKeyboardSelected = false,
                    )
                    setPage(resumeIdx)
                }
            }
        }
    }

    fun setPage(page: Int) {
        val clamped = page.coerceIn(0, wizardSteps.lastIndex)
        savedStateHandle[KEY_CURRENT_PAGE] = clamped
        val step = wizardSteps[clamped]
        if (step != WizardStepId.ENABLE_KEYBOARD && step != WizardStepId.SELECT_KEYBOARD) {
            stopPolling()
        }
    }

    fun nextPage() {
        val next = (pageFlow.value + 1).coerceAtMost(wizardSteps.lastIndex)
        setPage(next)
    }

    fun previousPage() {
        val prev = (pageFlow.value - 1).coerceAtLeast(0)
        setPage(prev)
    }

    fun refreshKeyboardStatus() {
        viewModelScope.launch(ioDispatcher) {
            _isChecking.value = true
            try {
                val enabled = keyboardStatusChecker.isEnabled()
                val selected = keyboardStatusChecker.isSelected()
                _keyboardStatus.value = Pair(enabled, selected)
                _isVaultSetUp.value = vaultKeyManager?.isVaultSetUp() ?: false
            } finally {
                _isChecking.value = false
            }
        }
    }

    fun startPolling(pollIntervalMillis: Long = KeyboardStatusObserver.DEFAULT_POLL_INTERVAL_MILLIS) {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch(ioDispatcher) {
            keyboardStatusObserver.observeStatus(pollIntervalMillis).collect { status ->
                _keyboardStatus.value = Pair(status.isEnabled, status.isSelected)
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun createInputMethodSettingsIntent(): Intent = keyboardStatusChecker.createInputMethodSettingsIntent()

    fun showInputMethodPicker() {
        keyboardStatusChecker.showInputMethodPicker()
    }

    fun confirmTileAdded() {
        viewModelScope.launch {
            onboardingPreferences.setTileConfirmed(true)
        }
    }

    fun onTryItSampleCopied(sampleText: String) {
        _tryItSampleTarget.value = sampleText
    }

    fun markOemBatteryDone() {
        _isOemBatteryDone.value = true
    }

    fun skipOemBatteryGuide() {
        _isOemBatterySkipped.value = true
        nextPage()
    }

    fun skipOnboarding(onFinished: () -> Unit) {
        stopPolling()
        viewModelScope.launch {
            if (!_isReplay.value) {
                onboardingPreferences.setOnboardingCompleted(true)
            }
            onFinished()
        }
    }

    fun finishOnboarding(onFinished: () -> Unit) {
        stopPolling()
        viewModelScope.launch {
            if (!_isReplay.value) {
                onboardingPreferences.setOnboardingCompleted(true)
            }
            onFinished()
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopPolling()
    }

    companion object {
        const val KEY_CURRENT_PAGE = "onboarding_current_page"
        private const val SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
    }
}
