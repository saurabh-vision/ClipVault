package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Metadata recorded upon successfully verified backup creation.
 * Notice: Zero credentials, passphrases, or clip/vault contents are stored.
 */
data class BackupMetadata(
    val timestamp: Long,
    val clipCount: Int,
    val vaultCount: Int,
)

/**
 * Access contract for recording and observing last backup timestamp and summary volume.
 */
interface BackupPreferences {
    val lastBackupInfoFlow: Flow<BackupMetadata?>
    suspend fun recordBackup(timestamp: Long, clipCount: Int, vaultCount: Int)
    suspend fun clearBackupMetadata()

    companion object {
        const val THIRTY_DAYS_MS: Long = 30L * 24 * 60 * 60 * 1000L
        const val BANNER_CLIP_THRESHOLD: Int = 50

        /**
         * Determines if the gentle in-app backup reminder banner should be rendered in Settings.
         */
        fun shouldShowBackupBanner(
            activeClipCount: Int,
            vaultEntryCount: Int,
            lastBackupTimestamp: Long?,
            nowMillis: Long,
        ): Boolean {
            val hasSignificantData = vaultEntryCount > 0 || activeClipCount >= BANNER_CLIP_THRESHOLD
            if (!hasSignificantData) return false
            if (lastBackupTimestamp == null) return true
            return (nowMillis - lastBackupTimestamp) > THIRTY_DAYS_MS
        }
    }
}

private val Context.backupDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_backup_preferences",
)

/**
 * Jetpack DataStore implementation of [BackupPreferences].
 */
@Singleton
class BackupPreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : BackupPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.backupDataStore)

    private companion object {
        val KEY_LAST_BACKUP_TIMESTAMP = longPreferencesKey("last_backup_timestamp")
        val KEY_LAST_BACKUP_CLIP_COUNT = intPreferencesKey("last_backup_clip_count")
        val KEY_LAST_BACKUP_VAULT_COUNT = intPreferencesKey("last_backup_vault_count")
    }

    override val lastBackupInfoFlow: Flow<BackupMetadata?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val timestamp = preferences[KEY_LAST_BACKUP_TIMESTAMP]
            if (timestamp != null && timestamp > 0L) {
                BackupMetadata(
                    timestamp = timestamp,
                    clipCount = preferences[KEY_LAST_BACKUP_CLIP_COUNT] ?: 0,
                    vaultCount = preferences[KEY_LAST_BACKUP_VAULT_COUNT] ?: 0,
                )
            } else {
                null
            }
        }

    override suspend fun recordBackup(timestamp: Long, clipCount: Int, vaultCount: Int) {
        dataStore.edit { preferences ->
            preferences[KEY_LAST_BACKUP_TIMESTAMP] = timestamp
            preferences[KEY_LAST_BACKUP_CLIP_COUNT] = clipCount
            preferences[KEY_LAST_BACKUP_VAULT_COUNT] = vaultCount
        }
    }

    override suspend fun clearBackupMetadata() {
        dataStore.edit { preferences ->
            preferences.remove(KEY_LAST_BACKUP_TIMESTAMP)
            preferences.remove(KEY_LAST_BACKUP_CLIP_COUNT)
            preferences.remove(KEY_LAST_BACKUP_VAULT_COUNT)
        }
    }
}

