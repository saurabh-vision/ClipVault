package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Operating mode for the ClipVault keyboard.
 */
enum class KeyboardMode {
    /**
     * Traditional QWERTY typing layer with a compact clips strip.
     * Default mode for everyday typing.
     */
    FULL,

    /**
     * Fast, lightweight clipboard and quick-paste panel only.
     */
    CLIPS_ONLY,
}

/**
 * Height scale for keyboard keys in FULL mode.
 */
enum class KeyHeight {
    SMALL,
    MEDIUM,
    LARGE,
}

/**
 * Persisted user preferences for keyboard behavior and layout.
 */
data class KeyboardSettings(
    val mode: KeyboardMode = KeyboardMode.FULL,
    val hapticsEnabled: Boolean = true,
    val soundEnabled: Boolean = false,
    val keyPreviewsEnabled: Boolean = true,
    val autoCapitalizeEnabled: Boolean = true,
    val numberRowEnabled: Boolean = false,
    val doubleSpacePeriodEnabled: Boolean = false,
    val keyHeight: KeyHeight = KeyHeight.MEDIUM,
)

/**
 * Access layer for persisting keyboard preferences.
 */
interface KeyboardPreferences {
    val keyboardSettingsFlow: Flow<KeyboardSettings>
    suspend fun setKeyboardMode(mode: KeyboardMode)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setSoundEnabled(enabled: Boolean)
    suspend fun setKeyPreviewsEnabled(enabled: Boolean)
    suspend fun setAutoCapitalizeEnabled(enabled: Boolean)
    suspend fun setNumberRowEnabled(enabled: Boolean)
    suspend fun setDoubleSpacePeriodEnabled(enabled: Boolean)
    suspend fun setKeyHeight(height: KeyHeight)
}

private val Context.keyboardPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "keyboard_preferences",
)

/**
 * Persists keyboard operating mode and typing configuration.
 * Corrupted or missing values fallback safely to defaults.
 */
@Singleton
class KeyboardPreferencesDataStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : KeyboardPreferences {

    private val dataStore = context.keyboardPreferencesDataStore

    override val keyboardSettingsFlow: Flow<KeyboardSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val modeStr = preferences[KEY_KEYBOARD_MODE]
            val haptics = preferences[KEY_KEYBOARD_HAPTICS] ?: true
            val sound = preferences[KEY_KEYBOARD_SOUND] ?: false
            val previews = preferences[KEY_KEY_PREVIEWS] ?: true
            val autoCap = preferences[KEY_AUTO_CAPITALIZE] ?: true
            val numberRow = preferences[KEY_NUMBER_ROW] ?: false
            val doubleSpace = preferences[KEY_DOUBLE_SPACE_PERIOD] ?: false
            val heightStr = preferences[KEY_KEY_HEIGHT]

            val mode = modeStr?.let { raw ->
                runCatching { KeyboardMode.valueOf(raw) }.getOrNull()
            } ?: KeyboardMode.FULL

            val keyHeight = heightStr?.let { raw ->
                runCatching { KeyHeight.valueOf(raw) }.getOrNull()
            } ?: KeyHeight.MEDIUM

            KeyboardSettings(
                mode = mode,
                hapticsEnabled = haptics,
                soundEnabled = sound,
                keyPreviewsEnabled = previews,
                autoCapitalizeEnabled = autoCap,
                numberRowEnabled = numberRow,
                doubleSpacePeriodEnabled = doubleSpace,
                keyHeight = keyHeight,
            )
        }

    override suspend fun setKeyboardMode(mode: KeyboardMode) {
        dataStore.edit { preferences ->
            preferences[KEY_KEYBOARD_MODE] = mode.name
        }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_KEYBOARD_HAPTICS] = enabled
        }
    }

    override suspend fun setSoundEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_KEYBOARD_SOUND] = enabled
        }
    }

    override suspend fun setKeyPreviewsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_KEY_PREVIEWS] = enabled
        }
    }

    override suspend fun setAutoCapitalizeEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_AUTO_CAPITALIZE] = enabled
        }
    }

    override suspend fun setNumberRowEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_NUMBER_ROW] = enabled
        }
    }

    override suspend fun setDoubleSpacePeriodEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_DOUBLE_SPACE_PERIOD] = enabled
        }
    }

    override suspend fun setKeyHeight(height: KeyHeight) {
        dataStore.edit { preferences ->
            preferences[KEY_KEY_HEIGHT] = height.name
        }
    }

    companion object {
        val KEY_KEYBOARD_MODE = stringPreferencesKey("keyboard_mode")
        val KEY_KEYBOARD_HAPTICS = booleanPreferencesKey("keyboard_haptics")
        val KEY_KEYBOARD_SOUND = booleanPreferencesKey("keyboard_sound")
        val KEY_KEY_PREVIEWS = booleanPreferencesKey("keyboard_key_previews")
        val KEY_AUTO_CAPITALIZE = booleanPreferencesKey("keyboard_auto_capitalize")
        val KEY_NUMBER_ROW = booleanPreferencesKey("keyboard_number_row")
        val KEY_DOUBLE_SPACE_PERIOD = booleanPreferencesKey("keyboard_double_space_period")
        val KEY_KEY_HEIGHT = stringPreferencesKey("keyboard_key_height")
    }
}
