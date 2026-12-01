package com.clipvault.app.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import com.clipvault.app.features.health.IssueType
import com.clipvault.app.features.health.OldPasswordThreshold
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HealthPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private fun createTestDataStore(): HealthPreferencesDataStore {
        val testFile = tempFolder.newFile("test_health_preferences.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile },
        )
        return HealthPreferencesDataStore(dataStore)
    }

    @Test
    fun defaultSettings_emitsExpectedValues() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.settingsFlow.test {
            val initial = awaitItem()
            assertEquals(OldPasswordThreshold.YEAR_1, initial.oldPasswordThreshold)
            assertFalse(initial.suggestTotp)
        }
    }
    }

    @Test
    fun updateSettings_persistsThresholdAndSuggestTotp() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.settingsFlow.test {
            awaitItem() // Default

            store.setOldPasswordThreshold(OldPasswordThreshold.DAY_90)
            assertEquals(OldPasswordThreshold.DAY_90, awaitItem().oldPasswordThreshold)

            store.setSuggestTotp(true)
            val updated = awaitItem()
            assertTrue(updated.suggestTotp)
            assertEquals(OldPasswordThreshold.DAY_90, updated.oldPasswordThreshold)
        }
    }
    }

    @Test
    fun ignoreAndUnignore_updatesIgnoredSet() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.ignoredIssuesFlow.test {
            assertEquals(emptySet<String>(), awaitItem())

            store.ignore(10L, IssueType.WEAK)
            assertEquals(setOf("10:WEAK"), awaitItem())

            store.ignore(20L, IssueType.COMMON)
            assertEquals(setOf("10:WEAK", "20:COMMON"), awaitItem())

            store.unignore(10L, IssueType.WEAK)
            assertEquals(setOf("20:COMMON"), awaitItem())

            store.clearAllIgnored()
            assertEquals(emptySet<String>(), awaitItem())
        }
    }
    }

    @Test
    fun pruneMissing_removesDeletedEntryIds() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.ignoredIssuesFlow.test {
            awaitItem() // empty

            store.ignore(1L, IssueType.WEAK)
            awaitItem()
            store.ignore(2L, IssueType.COMMON)
            awaitItem()
            store.ignore(3L, IssueType.OLD)
            awaitItem()

            // Keep only 1 and 3
            store.pruneMissing(setOf(1L, 3L))
            assertEquals(setOf("1:WEAK", "3:OLD"), awaitItem())
        }
    }
    }

    @Test
    fun clearPasswordIgnores_removesOnlyPasswordRelatedIssuesForTargetEntry() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.ignoredIssuesFlow.test {
            awaitItem() // empty

            // Entry 10 has WEAK, COMMON, and INSECURE_URL
            store.ignore(10L, IssueType.WEAK)
            awaitItem()
            store.ignore(10L, IssueType.COMMON)
            awaitItem()
            store.ignore(10L, IssueType.INSECURE_URL)
            awaitItem()

            // Entry 20 has WEAK
            store.ignore(20L, IssueType.WEAK)
            awaitItem()

            store.clearPasswordIgnores(10L)
            // 10:WEAK and 10:COMMON should be cleared, but 10:INSECURE_URL and 20:WEAK must remain
            assertEquals(setOf("10:INSECURE_URL", "20:WEAK"), awaitItem())
        }
    }
    }
}

