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
 * Interface for observing and managing search history and preference settings.
 */
interface SearchPreferences {
    val rememberRecentSearchesFlow: Flow<Boolean>
    val recentSearchesFlow: Flow<List<String>>

    suspend fun addSearchQuery(query: String)
    suspend fun removeSearchQuery(query: String)
    suspend fun clearRecentSearches()
    suspend fun setRememberRecentSearches(remember: Boolean)
}

private val Context.searchPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "search_preferences",
)

/**
 * Persists and streams search settings and recent search history.
 *
 * Privacy Note:
 * Recent search queries are stored locally in app-private DataStore preferences.
 * Users can disable recent search retention entirely; disabling immediately purges stored queries.
 */
@Singleton
class SearchPreferencesDataStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : SearchPreferences {
    private val dataStore = context.searchPreferencesDataStore

    override val rememberRecentSearchesFlow: Flow<Boolean> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[KEY_REMEMBER_SEARCHES] ?: true
        }

    override val recentSearchesFlow: Flow<List<String>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val raw = preferences[KEY_RECENT_SEARCHES] ?: ""
            parseRecentSearches(raw)
        }

    override suspend fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return

        dataStore.edit { preferences ->
            val remember = preferences[KEY_REMEMBER_SEARCHES] ?: true
            if (!remember) return@edit

            val current = parseRecentSearches(preferences[KEY_RECENT_SEARCHES] ?: "")
            val updated = (listOf(trimmed) + current)
                .distinct()
                .take(MAX_RECENT_SEARCHES)

            preferences[KEY_RECENT_SEARCHES] = serializeRecentSearches(updated)
        }
    }

    override suspend fun removeSearchQuery(query: String) {
        dataStore.edit { preferences ->
            val current = parseRecentSearches(preferences[KEY_RECENT_SEARCHES] ?: "")
            val updated = current.filter { it != query }
            preferences[KEY_RECENT_SEARCHES] = serializeRecentSearches(updated)
        }
    }

    override suspend fun clearRecentSearches() {
        dataStore.edit { preferences ->
            preferences[KEY_RECENT_SEARCHES] = ""
        }
    }

    override suspend fun setRememberRecentSearches(remember: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_REMEMBER_SEARCHES] = remember
            if (!remember) {
                preferences[KEY_RECENT_SEARCHES] = ""
            }
        }
    }

    companion object {
        val KEY_REMEMBER_SEARCHES = booleanPreferencesKey("remember_recent_searches")
        val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_searches_list")
        const val MAX_RECENT_SEARCHES: Int = 8
        private const val DELIMITER = "\n"

        fun parseRecentSearches(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            return raw.split(DELIMITER).map { it.trim() }.filter { it.isNotEmpty() }
        }

        fun serializeRecentSearches(items: List<String>): String {
            return items.joinToString(DELIMITER)
        }
    }
}
