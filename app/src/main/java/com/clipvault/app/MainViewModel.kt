package com.clipvault.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.OnboardingPreferences
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.ui.navigation.NavDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel responsible for cold-start gating, database readiness, and determining start destination.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    onboardingPreferences: OnboardingPreferences,
    private val databaseProvider: DatabaseProvider,
    securityPreferences: SecurityPreferences,
) : ViewModel() {

    val databaseState: StateFlow<DatabaseState> = databaseProvider.state

    val securitySettings: StateFlow<SecuritySettings> = securityPreferences.securitySettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = SecuritySettings(),
        )

    val startDestination: StateFlow<NavDestination?> = onboardingPreferences.onboardingStateFlow
        .map { state ->
            if (state.completed) {
                NavDestination.Clips
            } else {
                NavDestination.Onboarding(isReplay = false)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    fun retryDatabase() {
        databaseProvider.retry()
    }

    fun resetDatabase() {
        viewModelScope.launch {
            databaseProvider.resetDatabase()
        }
    }
}
