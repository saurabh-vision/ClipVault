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
 * Retention duration before items soft-deleted in trash are permanently purged.
 */
enum class TrashRetention(val days: Int?) {
    DAYS_7(7),
    DAYS_30(30),
    DAYS_90(90),
    NEVER(null);

    companion object {
        val DEFAULT: TrashRetention = DAYS_30
    }
}

/**
 * Retention duration before active history items are automatically moved to trash.
 */
enum class HistoryRetention(val days: Int?) {
    FOREVER(null),
    DAYS_30(30),
    DAYS_90(90),
    DAYS_180(180),
    DAYS_365(365);

    companion object {
        val DEFAULT: HistoryRetention = FOREVER
    }
}

/**
 * Encapsulates the user's data retention and automatic cleanup preferences.
 */
data class RetentionSettings(
    val trashRetention: TrashRetention = TrashRetention.DEFAULT,
    val historyRetention: HistoryRetention = HistoryRetention.DEFAULT,
    val autoDeleteExpired: Boolean = true,
)

/**
 * Interface for reading and persisting data retention and cleanup preferences.
 */
interface RetentionPreferences {
    val retentionSettingsFlow: Flow<RetentionSettings>

    suspend fun setTrashRetention(retention: TrashRetention)
    suspend fun setHistoryRetention(retention: HistoryRetention)
    suspend fun setAutoDeleteExpired(enabled: Boolean)
}

private val Context.retentionPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "retention_preferences",
)

/**
 * Persists and streams data retention and cleanup preferences via Jetpack DataStore.
 * Resilient against corrupted or unexpected values with default fallbacks.
 */
@Singleton
class RetentionPreferencesDataStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : RetentionPreferences {

    private val dataStore = context.retentionPreferencesDataStore

    override val retentionSettingsFlow: Flow<RetentionSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val trashStr = preferences[KEY_TRASH_RETENTION]
            val historyStr = preferences[KEY_HISTORY_RETENTION]
            val autoDeleteExpired = preferences[KEY_AUTO_DELETE_EXPIRED] ?: true

            val trashRetention = trashStr?.let { raw ->
                runCatching { TrashRetention.valueOf(raw) }.getOrNull()
            } ?: TrashRetention.DEFAULT

            val historyRetention = historyStr?.let { raw ->
                runCatching { HistoryRetention.valueOf(raw) }.getOrNull()
            } ?: HistoryRetention.DEFAULT

            RetentionSettings(
                trashRetention = trashRetention,
                historyRetention = historyRetention,
                autoDeleteExpired = autoDeleteExpired,
            )
        }

    override suspend fun setTrashRetention(retention: TrashRetention) {
        dataStore.edit { preferences ->
            preferences[KEY_TRASH_RETENTION] = retention.name
        }
    }

    override suspend fun setHistoryRetention(retention: HistoryRetention) {
        dataStore.edit { preferences ->
            preferences[KEY_HISTORY_RETENTION] = retention.name
        }
    }

    override suspend fun setAutoDeleteExpired(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_AUTO_DELETE_EXPIRED] = enabled
        }
    }

    companion object {
        val KEY_TRASH_RETENTION = stringPreferencesKey("trash_retention")
        val KEY_HISTORY_RETENTION = stringPreferencesKey("history_retention")
        val KEY_AUTO_DELETE_EXPIRED = booleanPreferencesKey("auto_delete_expired")
    }
}
