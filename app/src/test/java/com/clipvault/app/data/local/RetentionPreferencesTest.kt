package com.clipvault.app.data.local

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionPreferencesTest {

    @Test
    fun defaultSettings_hasSensibleSafeDefaults() {
        val settings = RetentionSettings()
        assertEquals(TrashRetention.DAYS_30, settings.trashRetention)
        assertEquals(HistoryRetention.FOREVER, settings.historyRetention)
        assertTrue(settings.autoDeleteExpired)
    }

    @Test
    fun fakeRetentionPreferences_settersUpdateFlow() {
        runTest {
        val preferences = FakeRetentionPreferences()

        preferences.retentionSettingsFlow.test {
            val initial = awaitItem()
            assertEquals(TrashRetention.DAYS_30, initial.trashRetention)
            assertEquals(HistoryRetention.FOREVER, initial.historyRetention)
            assertTrue(initial.autoDeleteExpired)

            preferences.setTrashRetention(TrashRetention.DAYS_90)
            val updated1 = awaitItem()
            assertEquals(TrashRetention.DAYS_90, updated1.trashRetention)

            preferences.setHistoryRetention(HistoryRetention.DAYS_30)
            val updated2 = awaitItem()
            assertEquals(HistoryRetention.DAYS_30, updated2.historyRetention)

            preferences.setAutoDeleteExpired(false)
            val updated3 = awaitItem()
            assertFalse(updated3.autoDeleteExpired)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun enumParsing_handlesCorruptedOrUnknownValues_safelyFallingBackToDefaults() {
        val unknownTrash = "CORRUPTED_VALUE"
        val parsedTrash = runCatching {
            TrashRetention.valueOf(unknownTrash)
        }.getOrNull() ?: TrashRetention.DEFAULT
        assertEquals(TrashRetention.DAYS_30, parsedTrash)

        val unknownHistory = "INVALID_365_YEARS"
        val parsedHistory = runCatching {
            HistoryRetention.valueOf(unknownHistory)
        }.getOrNull() ?: HistoryRetention.DEFAULT
        assertEquals(HistoryRetention.FOREVER, parsedHistory)
    }
}
