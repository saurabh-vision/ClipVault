package com.clipvault.app.data.local

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentSearchesTest {

    @Test
    fun serialization_roundTrip_preservesItems() {
        val original = listOf("kotlin", "compose ui", "room database")
        val serialized = SearchPreferencesDataStore.serializeRecentSearches(original)
        val deserialized = SearchPreferencesDataStore.parseRecentSearches(serialized)

        assertEquals(original, deserialized)
    }

    @Test
    fun serialization_emptyString_returnsEmptyList() {
        val deserialized = SearchPreferencesDataStore.parseRecentSearches("")
        assertTrue(deserialized.isEmpty())
    }

    @Test
    fun fakeSearchPreferences_addSearchQuery_placesNewestFirstAndDeduplicates() {
        runTest {
        val prefs = FakeSearchPreferences()

        prefs.addSearchQuery("first")
        prefs.addSearchQuery("second")
        prefs.addSearchQuery("first")

        prefs.recentSearchesFlow.test {
            val list = awaitItem()
            assertEquals(listOf("first", "second"), list)
        }
    }
    }

    @Test
    fun fakeSearchPreferences_capsAtMaxRecentSearches() {
        runTest {
        val prefs = FakeSearchPreferences()

        repeat(12) { i ->
            prefs.addSearchQuery("query_$i")
        }

        prefs.recentSearchesFlow.test {
            val list = awaitItem()
            assertEquals(FakeSearchPreferences.MAX_RECENT_SEARCHES, list.size)
            assertEquals("query_11", list.first())
        }
    }
    }

    @Test
    fun fakeSearchPreferences_disablingRemember_clearsExistingSearches() {
        runTest {
        val prefs = FakeSearchPreferences()
        prefs.addSearchQuery("private query")

        prefs.setRememberRecentSearches(false)

        prefs.recentSearchesFlow.test {
            val list = awaitItem()
            assertTrue(list.isEmpty())
        }
    }
    }
}

