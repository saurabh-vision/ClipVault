package com.clipvault.app.features.onboarding

import android.content.Intent
import android.os.Build
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.OnboardingPreferences
import com.clipvault.app.di.IoDispatcher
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * ViewModel governing the 3-step first-run onboarding sequence.
 *
 * Preserves the active page index across process death and configuration changes via [SavedStateHandle].
 * Owns lifecycle-aware polling for keyboard enablement without leaky composable side effects.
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
    )

    private val initialPage = savedStateHandle.get<Int>(KEY_CURRENT_PAGE) ?: OnboardingUiState.PAGE_WELCOME

    private val pageFlow: StateFlow<Int> = savedStateHandle.getStateFlow(
        key = KEY_CURRENT_PAGE,
        initialValue = initialPage,
    )

    private val _keyboardStatus = MutableStateFlow(
        Pair(first = false, second = false),
    )
    private val _isVaultSetUp = MutableStateFlow(false)

    private val _isChecking = MutableStateFlow(false)
    private val _isReplay = MutableStateFlow(false)
    private val _isOemBatteryDone = MutableStateFlow(false)
    private val _isOemBatterySkipped = MutableStateFlow(false)

    private var pollingJob: Job? = null

    private val oemManufacturer: String = Build.MANUFACTURER.orEmpty()
    private val needsOemBatteryPrompt: Boolean = isAggressiveBatteryOem(oemManufacturer)
    private val displayOemName: String = oemManufacturer.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
    }

    private val statusTripleFlow = combine(
        _keyboardStatus,
        _isVaultSetUp,
        _isChecking,
    ) { keyboard, vaultSetUp, isChecking ->
        Triple(keyboard, vaultSetUp, isChecking)
    }

    private val oemBatteryStateFlow = combine(_isOemBatteryDone, _isOemBatterySkipped) { done, skipped ->
        done to skipped
    }

    val uiState: StateFlow<OnboardingUiState> = combine(
        pageFlow,
        statusTripleFlow,
        _isReplay,
        oemBatteryStateFlow,
    ) { page, statusTriple, isReplay, oemState ->
        val (enabled, selected) = statusTriple.first
        val vaultSetUp = statusTriple.second
        val isChecking = statusTriple.third
        val (oemDone, oemSkipped) = oemState
        OnboardingUiState(
            currentPage = page,
            isKeyboardEnabled = enabled,
            isKeyboardSelected = selected,
            isVaultSetUp = vaultSetUp,
            isOemBatteryPromptNeeded = needsOemBatteryPrompt,
            isOemBatteryDone = oemDone,
            isOemBatterySkipped = oemSkipped,
            oemName = displayOemName,
            isChecking = isChecking,
            isReplay = isReplay,
        )
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = OnboardingUiState(
                currentPage = initialPage,
                isOemBatteryPromptNeeded = needsOemBatteryPrompt,
                oemName = displayOemName,
            ),
        )

    init {
        refreshKeyboardStatus()
    }

    fun initReplay(isReplay: Boolean) {
        _isReplay.value = isReplay
    }

    fun setPage(page: Int) {
        val clamped = page.coerceIn(OnboardingUiState.PAGE_WELCOME, OnboardingUiState.PAGE_ALL_SET)
        savedStateHandle[KEY_CURRENT_PAGE] = clamped
        if (clamped != OnboardingUiState.PAGE_ENABLE_KEYBOARD) {
            stopPolling()
        }
    }

    fun nextPage() {
        val next = (pageFlow.value + 1).coerceAtMost(OnboardingUiState.PAGE_ALL_SET)
        setPage(next)
    }

    fun previousPage() {
        val prev = (pageFlow.value - 1).coerceAtLeast(OnboardingUiState.PAGE_WELCOME)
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

    fun createInputMethodSettingsIntent(): Intent {
        return keyboardStatusChecker.createInputMethodSettingsIntent()
    }

    fun showInputMethodPicker() {
        keyboardStatusChecker.showInputMethodPicker()
    }

    fun markOemBatteryDone() {
        _isOemBatteryDone.value = true
    }

    fun skipOemBatteryGuide() {
        _isOemBatterySkipped.value = true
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

        private val AGGRESSIVE_BATTERY_OEMS = setOf(
            "xiaomi",
            "redmi",
            "poco",
            "oppo",
            "realme",
            "vivo",
            "oneplus",
            "huawei",
            "honor",
            "samsung",
        )

        internal fun isAggressiveBatteryOem(manufacturer: String): Boolean {
            val normalized = manufacturer.trim().lowercase(Locale.ROOT)
            return AGGRESSIVE_BATTERY_OEMS.any { normalized.contains(it) }
        }
    }
}

