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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Preferences store for per-template remembered variable values and one-time hints.
 */
interface TemplatePreferences {
    val hintDismissedFlow: Flow<Boolean>
    suspend fun setHintDismissed(dismissed: Boolean)
    suspend fun getSavedValues(templateId: Long): Map<String, String>
    suspend fun saveValues(templateId: Long, values: Map<String, String>)
    suspend fun clearAllSavedValues()
}

private val Context.templatePreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "template_preferences",
)

@Singleton
class TemplatePreferencesDataStore @Inject constructor(
    @ApplicationContext context: Context,
) : TemplatePreferences {

    private val dataStore = context.templatePreferencesDataStore

    override val hintDismissedFlow: Flow<Boolean> = dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs -> prefs[KEY_HINT_DISMISSED] ?: false }

    override suspend fun setHintDismissed(dismissed: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HINT_DISMISSED] = dismissed
        }
    }

    override suspend fun getSavedValues(templateId: Long): Map<String, String> {
        if (templateId <= 0L) return emptyMap()
        val raw = dataStore.data
            .catch { e ->
                if (e is IOException) emit(emptyPreferences()) else throw e
            }
            .first()[valuesKey(templateId)]
            ?: return emptyMap()

        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, json.optString(key, ""))
                }
            }
        }.getOrDefault(emptyMap())
    }

    override suspend fun saveValues(templateId: Long, values: Map<String, String>) {
        if (templateId <= 0L) return
        val sanitized = values.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
        dataStore.edit { prefs ->
            if (sanitized.isEmpty()) {
                prefs.remove(valuesKey(templateId))
            } else {
                val json = JSONObject()
                sanitized.forEach { (k, v) -> json.put(k, v) }
                prefs[valuesKey(templateId)] = json.toString()
            }
        }
    }

    override suspend fun clearAllSavedValues() {
        dataStore.edit { prefs ->
            val toRemove = prefs.asMap().keys.filter { it.name.startsWith("template_vars_") }
            toRemove.forEach { prefs.remove(it) }
        }
    }

    companion object {
        private val KEY_HINT_DISMISSED = booleanPreferencesKey("templates_hint_dismissed")
        private fun valuesKey(templateId: Long) = stringPreferencesKey("template_vars_$templateId")
    }
}
