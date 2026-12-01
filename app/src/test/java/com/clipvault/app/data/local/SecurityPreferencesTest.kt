package com.clipvault.app.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private fun createTestDataStore(): SecurityPreferencesDataStore {
        val testFile = tempFolder.newFile("test_security_preferences.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile },
        )
        return SecurityPreferencesDataStore(dataStore)
    }

    @Test
    fun defaultSettings_emitsExpectedValues() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            val initial = awaitItem()
            assertEquals(AutoLockTimeout.MIN_1, initial.autoLockTimeout)
            assertTrue(initial.lockOnScreenOff)
            assertFalse(initial.blockScreenshotsGlobally)
            assertEquals(ClearDelay.SEC_30, initial.clearDelay)
            assertTrue(initial.clearOnLock)
            assertTrue(initial.applyToSensitiveClips)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setAutoLockTimeout_persistsCorrectly() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            assertEquals(AutoLockTimeout.MIN_1, awaitItem().autoLockTimeout)

            store.setAutoLockTimeout(AutoLockTimeout.IMMEDIATE)
            assertEquals(AutoLockTimeout.IMMEDIATE, awaitItem().autoLockTimeout)

            store.setAutoLockTimeout(AutoLockTimeout.MIN_15)
            assertEquals(AutoLockTimeout.MIN_15, awaitItem().autoLockTimeout)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setLockOnScreenOff_persistsCorrectly() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            assertTrue(awaitItem().lockOnScreenOff)

            store.setLockOnScreenOff(false)
            assertFalse(awaitItem().lockOnScreenOff)

            store.setLockOnScreenOff(true)
            assertTrue(awaitItem().lockOnScreenOff)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setBlockScreenshotsGlobally_persistsCorrectly() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            assertFalse(awaitItem().blockScreenshotsGlobally)

            store.setBlockScreenshotsGlobally(true)
            assertTrue(awaitItem().blockScreenshotsGlobally)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setClearDelay_persistsCorrectly() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            assertEquals(ClearDelay.SEC_30, awaitItem().clearDelay)

            store.setClearDelay(ClearDelay.OFF)
            assertEquals(ClearDelay.OFF, awaitItem().clearDelay)

            store.setClearDelay(ClearDelay.MIN_2)
            assertEquals(ClearDelay.MIN_2, awaitItem().clearDelay)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setClearOnLock_persistsCorrectly() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            assertTrue(awaitItem().clearOnLock)

            store.setClearOnLock(false)
            assertFalse(awaitItem().clearOnLock)

            store.setClearOnLock(true)
            assertTrue(awaitItem().clearOnLock)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setApplyToSensitiveClips_persistsCorrectly() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            assertTrue(awaitItem().applyToSensitiveClips)

            store.setApplyToSensitiveClips(false)
            assertFalse(awaitItem().applyToSensitiveClips)

            store.setApplyToSensitiveClips(true)
            assertTrue(awaitItem().applyToSensitiveClips)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun corruptedClearDelay_fallsBackToDefault() {
        runTest(testDispatcher) {
        val testFile = tempFolder.newFile("corrupted_clear_delay.preferences_pb")
        val rawDataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile },
        )
        rawDataStore.edit { prefs ->
            prefs[SecurityPreferencesDataStore.KEY_CLEAR_DELAY] = "CORRUPTED_VALUE"
        }

        val store = SecurityPreferencesDataStore(rawDataStore)
        store.securitySettingsFlow.test {
            val item = awaitItem()
            assertEquals(ClearDelay.SEC_30, item.clearDelay)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun pendingClearRecord_persistsAndClears() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.pendingClearFlow.test {
            assertNull(awaitItem())

            val record = PendingClearRecord(deadlineEpochMs = 123456789L, writtenTextHash = "hash_abc_123")
            store.setPendingClear(record)
            assertEquals(record, awaitItem())

            store.clearPendingClear()
            assertNull(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun totpDisplayPreferences_defaultsAndPersists() {
        runTest(testDispatcher) {
        val store = createTestDataStore()
        store.securitySettingsFlow.test {
            val initial = awaitItem()
            assertFalse(initial.hideCodesUntilTapped)
            assertTrue(initial.groupCodeDigits)
            assertTrue(initial.showTimeWarning)

            store.setHideCodesUntilTapped(true)
            assertTrue(awaitItem().hideCodesUntilTapped)

            store.setGroupCodeDigits(false)
            assertFalse(awaitItem().groupCodeDigits)

            store.setShowTimeWarning(false)
            assertFalse(awaitItem().showTimeWarning)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }
}
