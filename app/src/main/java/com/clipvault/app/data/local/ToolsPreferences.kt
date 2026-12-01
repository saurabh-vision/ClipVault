package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persisted user preferences controlling quick smart actions and local link safety checks.
 */
data class ToolsSettings(
    val showActionButton: Boolean = true,
    val stripTrackingOnOpen: Boolean = false,
    val warnLookalikeLinks: Boolean = true,
)

/**
 * Access contract for smart action and link safety preferences.
 */
interface ToolsPreferences {
    val toolsSettingsFlow: Flow<ToolsSettings>

    suspend fun setShowActionButton(show: Boolean)
    suspend fun setStripTrackingOnOpen(strip: Boolean)
    suspend fun setWarnLookalikeLinks(warn: Boolean)
}

private val Context.toolsPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_tools_preferences",
)

/**
 * Jetpack DataStore implementation of [ToolsPreferences] with safe defaults on I/O errors.
 */
@Singleton
class ToolsPreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : ToolsPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.toolsPreferencesDataStore)

    override val toolsSettingsFlow: Flow<ToolsSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            ToolsSettings(
                showActionButton = prefs[KEY_SHOW_ACTION_BUTTON] ?: true,
                stripTrackingOnOpen = prefs[KEY_STRIP_TRACKING_ON_OPEN] ?: false,
                warnLookalikeLinks = prefs[KEY_WARN_LOOKALIKE_LINKS] ?: true,
            )
        }

    override suspend fun setShowActionButton(show: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_ACTION_BUTTON] = show
        }
    }

    override suspend fun setStripTrackingOnOpen(strip: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_STRIP_TRACKING_ON_OPEN] = strip
        }
    }

    override suspend fun setWarnLookalikeLinks(warn: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_WARN_LOOKALIKE_LINKS] = warn
        }
    }

    companion object {
        val KEY_SHOW_ACTION_BUTTON = booleanPreferencesKey("tools_show_action_button")
        val KEY_STRIP_TRACKING_ON_OPEN = booleanPreferencesKey("tools_strip_tracking_on_open")
        val KEY_WARN_LOOKALIKE_LINKS = booleanPreferencesKey("tools_warn_lookalike_links")
    }
}

