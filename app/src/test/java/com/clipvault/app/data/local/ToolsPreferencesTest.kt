package com.clipvault.app.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ToolsPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @After
    fun tearDown() {
        testScope.cancel()
    }

    private fun createTestDataStore(): ToolsPreferencesDataStore {
        val testFile = tempFolder.newFile("test_tools_preferences.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile },
        )
        return ToolsPreferencesDataStore(dataStore)
    }

    @Test
    fun defaultSettings_emitsExpectedDefaults() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.toolsSettingsFlow.test {
            val initial = awaitItem()
            assertTrue(initial.showActionButton)
            assertFalse(initial.stripTrackingOnOpen)
            assertTrue(initial.warnLookalikeLinks)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun updateSettings_persistsAllToolsToggles() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.toolsSettingsFlow.test {
            awaitItem()

            store.setShowActionButton(false)
            val afterActionButton = awaitItem()
            assertFalse(afterActionButton.showActionButton)
            assertFalse(afterActionButton.stripTrackingOnOpen)
            assertTrue(afterActionButton.warnLookalikeLinks)

            store.setStripTrackingOnOpen(true)
            val afterStrip = awaitItem()
            assertFalse(afterStrip.showActionButton)
            assertTrue(afterStrip.stripTrackingOnOpen)
            assertTrue(afterStrip.warnLookalikeLinks)

            store.setWarnLookalikeLinks(false)
            val afterWarn = awaitItem()
            assertFalse(afterWarn.showActionButton)
            assertTrue(afterWarn.stripTrackingOnOpen)
            assertFalse(afterWarn.warnLookalikeLinks)
            assertEquals(
                ToolsSettings(
                    showActionButton = false,
                    stripTrackingOnOpen = true,
                    warnLookalikeLinks = false,
                ),
                afterWarn,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }
    }
}

