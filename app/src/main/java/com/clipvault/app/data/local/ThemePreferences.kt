package com.clipvault.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings
import com.clipvault.app.ui.theme.defaultAccentSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists and streams user theme preferences using Jetpack DataStore Preferences.
 * Ensures resilient fallbacks for corrupted or missing values to guarantee crash-free startup.
 */
@Singleton
class ThemePreferencesDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_ACCENT_SOURCE = stringPreferencesKey("accent_source")
        val KEY_AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        val KEY_HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
    }

    val themeSettingsFlow: Flow<ThemeSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val modeString = preferences[KEY_THEME_MODE]
            val accentString = preferences[KEY_ACCENT_SOURCE]
            val amoled = preferences[KEY_AMOLED_BLACK] ?: false
            val highContrast = preferences[KEY_HIGH_CONTRAST] ?: false

            val mode = modeString?.let { raw ->
                runCatching { ThemeMode.valueOf(raw) }.getOrNull()
            } ?: ThemeMode.SYSTEM

            val accent = accentString?.let { raw ->
                runCatching { AccentSource.valueOf(raw) }.getOrNull()
            } ?: defaultAccentSource()

            ThemeSettings(
                mode = mode,
                accent = accent,
                amoledBlack = amoled,
                highContrast = highContrast,
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { preferences ->
            preferences[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setAccentSource(accent: AccentSource) {
        dataStore.edit { preferences ->
            preferences[KEY_ACCENT_SOURCE] = accent.name
        }
    }

    suspend fun setAmoledBlack(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_AMOLED_BLACK] = enabled
        }
    }

    suspend fun setHighContrast(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_HIGH_CONTRAST] = enabled
        }
    }

    suspend fun updateThemeSettings(settings: ThemeSettings) {
        dataStore.edit { preferences ->
            preferences[KEY_THEME_MODE] = settings.mode.name
            preferences[KEY_ACCENT_SOURCE] = settings.accent.name
            preferences[KEY_AMOLED_BLACK] = settings.amoledBlack
            preferences[KEY_HIGH_CONTRAST] = settings.highContrast
        }
    }
}

