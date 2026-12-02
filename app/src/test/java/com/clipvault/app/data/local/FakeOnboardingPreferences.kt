package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeOnboardingPreferences(
    initialState: OnboardingState = OnboardingState(),
) : OnboardingPreferences {

    private val _stateFlow = MutableStateFlow(initialState)
    override val onboardingStateFlow: Flow<OnboardingState> = _stateFlow.asStateFlow()

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        _stateFlow.update { it.copy(completed = completed) }
    }

    override suspend fun setOnboardingVersion(version: Int) {
        _stateFlow.update { it.copy(version = version) }
    }

    override suspend fun setTileConfirmed(confirmed: Boolean) {
        _stateFlow.update { it.copy(tileConfirmed = confirmed) }
    }

    override suspend fun setOemTipDismissed(dismissed: Boolean) {
        _stateFlow.update { it.copy(oemTipDismissed = dismissed) }
    }
}

