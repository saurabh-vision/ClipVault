package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persisted state of the first-run onboarding flow.
 *
 * @property completed Whether the user has completed or skipped the initial onboarding flow.
 * @property version Schema/feature version of the onboarding flow (allows re-showing new steps in future versions).
 */
data class OnboardingState(
    val completed: Boolean = false,
    val version: Int = DEFAULT_ONBOARDING_VERSION,
) {
    companion object {
        const val DEFAULT_ONBOARDING_VERSION: Int = 1
    }
}

/**
 * Access layer for persisting onboarding status and version gating.
 */
interface OnboardingPreferences {
    val onboardingStateFlow: Flow<OnboardingState>
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setOnboardingVersion(version: Int)

    companion object {
        const val CURRENT_ONBOARDING_VERSION: Int = 1
    }
}

private val Context.onboardingPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "onboarding_preferences",
)

/**
 * Persists onboarding completion and version using DataStore Preferences with safe fallbacks.
 */
@Singleton
class OnboardingPreferencesDataStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : OnboardingPreferences {

    private val dataStore = context.onboardingPreferencesDataStore

    override val onboardingStateFlow: Flow<OnboardingState> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val completed = preferences[KEY_ONBOARDING_COMPLETED] ?: false
            val version = preferences[KEY_ONBOARDING_VERSION] ?: OnboardingState.DEFAULT_ONBOARDING_VERSION
            OnboardingState(
                completed = completed,
                version = version,
            )
        }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    override suspend fun setOnboardingVersion(version: Int) {
        dataStore.edit { preferences ->
            preferences[KEY_ONBOARDING_VERSION] = version
        }
    }

    companion object {
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val KEY_ONBOARDING_VERSION = intPreferencesKey("onboarding_version")
    }
}
