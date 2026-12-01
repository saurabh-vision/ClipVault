package com.clipvault.app.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.clipvault.app.features.importer.DuplicatesPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ImportPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `persists only allowed defaults and safely falls back on unknown enum values`() {
        runTest {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val file = tempFolder.newFile("import_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        val prefs = ImportPreferencesDataStore(dataStore)

        val initial = prefs.defaults.first()
        assertEquals(DuplicatesPolicy.SKIP, initial.duplicatesPolicy)
        assertEquals(true, initial.createFolders)
        assertEquals(false, initial.includeRecycleBin)

        prefs.setDuplicatesPolicy(DuplicatesPolicy.IMPORT_ALL)
        prefs.setCreateFolders(false)
        prefs.setIncludeRecycleBin(true)

        val updated = prefs.defaults.first()
        assertEquals(DuplicatesPolicy.IMPORT_ALL, updated.duplicatesPolicy)
        assertEquals(false, updated.createFolders)
        assertEquals(true, updated.includeRecycleBin)

        // Unknown/corrupt enum falls back safely to SKIP
        dataStore.edit { p ->
            p[stringPreferencesKey("duplicates_policy")] = "CORRUPT_FUTURE_POLICY"
        }
        assertEquals(DuplicatesPolicy.SKIP, prefs.duplicatesPolicy.first())
    }
    }
}

