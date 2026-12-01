package com.clipvault.app.data.local

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.clipvault.app.features.importer.DuplicatesPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot of persisted UI-only import defaults.
 * Contains zero URIs, filenames, timestamps, counts, or column mappings.
 */
data class ImportUiDefaults(
    val duplicatesPolicy: DuplicatesPolicy = DuplicatesPolicy.DEFAULT,
    val createFolders: Boolean = DEFAULT_CREATE_FOLDERS,
    val includeRecycleBin: Boolean = DEFAULT_INCLUDE_RECYCLE_BIN,
) {
    companion object {
        const val DEFAULT_CREATE_FOLDERS = true
        const val DEFAULT_INCLUDE_RECYCLE_BIN = false
    }
}

/**
 * Persists only non-sensitive UI default toggles for the offline vault importer.
 */
interface ImportPreferences {
    val defaults: Flow<ImportUiDefaults>
    val duplicatesPolicy: Flow<DuplicatesPolicy>
    val createFolders: Flow<Boolean>
    val includeRecycleBin: Flow<Boolean>

    suspend fun setDuplicatesPolicy(policy: DuplicatesPolicy)
    suspend fun setCreateFolders(enabled: Boolean)
    suspend fun setIncludeRecycleBin(enabled: Boolean)
}

@Singleton
class ImportPreferencesDataStore @VisibleForTesting internal constructor(
    private val dataStore: DataStore<Preferences>,
) : ImportPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { context.preferencesDataStoreFile(STORE_NAME) },
        ),
    )

    private val safeData: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) {
            emit(emptyPreferences())
        } else {
            throw error
        }
    }

    override val defaults: Flow<ImportUiDefaults> = safeData.map { prefs ->
        ImportUiDefaults(
            duplicatesPolicy = DuplicatesPolicy.fromString(prefs[KEY_DUPLICATES_POLICY]),
            createFolders = prefs[KEY_CREATE_FOLDERS] ?: ImportUiDefaults.DEFAULT_CREATE_FOLDERS,
            includeRecycleBin = prefs[KEY_INCLUDE_RECYCLE_BIN] ?: ImportUiDefaults.DEFAULT_INCLUDE_RECYCLE_BIN,
        )
    }

    override val duplicatesPolicy: Flow<DuplicatesPolicy> = defaults.map { it.duplicatesPolicy }

    override val createFolders: Flow<Boolean> = defaults.map { it.createFolders }

    override val includeRecycleBin: Flow<Boolean> = defaults.map { it.includeRecycleBin }

    override suspend fun setDuplicatesPolicy(policy: DuplicatesPolicy) {
        dataStore.edit { prefs ->
            prefs[KEY_DUPLICATES_POLICY] = policy.name
        }
    }

    override suspend fun setCreateFolders(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CREATE_FOLDERS] = enabled
        }
    }

    override suspend fun setIncludeRecycleBin(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_INCLUDE_RECYCLE_BIN] = enabled
        }
    }

    companion object {
        const val STORE_NAME = "clipvault_import_preferences"
        val KEY_DUPLICATES_POLICY = stringPreferencesKey("duplicates_policy")
        val KEY_CREATE_FOLDERS = booleanPreferencesKey("create_folders")
        val KEY_INCLUDE_RECYCLE_BIN = booleanPreferencesKey("include_recycle_bin")
    }
}

