package com.clipvault.app.features.autofill

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import com.clipvault.app.data.local.AutofillPreferencesDataStore
import com.clipvault.app.data.local.MatchingMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AutofillPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private fun createPreferences(): AutofillPreferencesDataStore {
        val testFile = tempFolder.newFile("test_autofill_preferences.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile },
        )
        return AutofillPreferencesDataStore(dataStore)
    }

    @Test
    fun defaultSettings_matchExpectedValues() {
        runTest(testDispatcher) {
        val preferences = createPreferences()
        preferences.settingsFlow.test {
            val initial = awaitItem()
            assertEquals(MatchingMode.BASE_DOMAIN, initial.matchingMode)
            assertFalse(initial.allowOnNonHttps)
            assertTrue(initial.offerToSaveLogins)
            assertTrue(initial.showUnlockPrompt)
            assertTrue(initial.blocklist.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setMatchingMode_persistsCorrectly() {
        runTest(testDispatcher) {
        val preferences = createPreferences()
        preferences.settingsFlow.test {
            assertEquals(MatchingMode.BASE_DOMAIN, awaitItem().matchingMode)

            preferences.setMatchingMode(MatchingMode.EXACT_HOST)
            assertEquals(MatchingMode.EXACT_HOST, awaitItem().matchingMode)

            preferences.setMatchingMode(MatchingMode.BASE_DOMAIN)
            assertEquals(MatchingMode.BASE_DOMAIN, awaitItem().matchingMode)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun booleanSettings_persistCorrectly() {
        runTest(testDispatcher) {
        val preferences = createPreferences()
        preferences.settingsFlow.test {
            val initial = awaitItem()
            assertFalse(initial.allowOnNonHttps)
            assertTrue(initial.offerToSaveLogins)
            assertTrue(initial.showUnlockPrompt)

            preferences.setAllowOnNonHttps(true)
            assertTrue(awaitItem().allowOnNonHttps)

            preferences.setOfferToSaveLogins(false)
            assertFalse(awaitItem().offerToSaveLogins)

            preferences.setShowUnlockPrompt(false)
            assertFalse(awaitItem().showUnlockPrompt)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun blocklistValidation_acceptsValidDomainsAndPackages() {
        assertTrue(AutofillPreferencesDataStore.isValidBlocklistItem("example.com"))
        assertTrue(AutofillPreferencesDataStore.isValidBlocklistItem("sub.domain.co.uk"))
        assertTrue(AutofillPreferencesDataStore.isValidBlocklistItem("localhost"))
        assertTrue(AutofillPreferencesDataStore.isValidBlocklistItem("com.android.chrome"))
        assertTrue(AutofillPreferencesDataStore.isValidBlocklistItem("org.mozilla.firefox"))

        assertFalse(AutofillPreferencesDataStore.isValidBlocklistItem(""))
        assertFalse(AutofillPreferencesDataStore.isValidBlocklistItem("   "))
        assertFalse(AutofillPreferencesDataStore.isValidBlocklistItem("invalid domain with spaces"))
        assertFalse(AutofillPreferencesDataStore.isValidBlocklistItem("http://example.com"))
        assertFalse(AutofillPreferencesDataStore.isValidBlocklistItem("a".repeat(256)))
    }

    @Test
    fun blocklist_addRemoveAndClear_respectsCap() {
        runTest(testDispatcher) {
        val preferences = createPreferences()
        preferences.settingsFlow.test {
            assertTrue(awaitItem().blocklist.isEmpty())

            val addedDomain = preferences.addToBlocklist("example.com")
            assertTrue(addedDomain)
            assertEquals(setOf("example.com"), awaitItem().blocklist)

            val addedPkg = preferences.addToBlocklist("com.foo.bar")
            assertTrue(addedPkg)
            assertEquals(setOf("example.com", "com.foo.bar"), awaitItem().blocklist)

            val rejectedInvalid = preferences.addToBlocklist("invalid item!!")
            assertFalse(rejectedInvalid)

            preferences.removeFromBlocklist("example.com")
            assertEquals(setOf("com.foo.bar"), awaitItem().blocklist)

            preferences.clearBlocklist()
            assertTrue(awaitItem().blocklist.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun blocklist_enforcesMax200Cap() {
        runTest(testDispatcher) {
        val preferences = createPreferences()
        for (i in 1..AutofillPreferencesDataStore.MAX_BLOCKLIST_ITEMS) {
            val added = preferences.addToBlocklist("site$i.example.com")
            assertTrue(added)
        }

        // 201st addition must be rejected
        val overflow = preferences.addToBlocklist("overflow.example.com")
        assertFalse(overflow)

        preferences.settingsFlow.test {
            val items = awaitItem().blocklist
            assertEquals(AutofillPreferencesDataStore.MAX_BLOCKLIST_ITEMS, items.size)
            assertFalse(items.contains("overflow.example.com"))
            cancelAndIgnoreRemainingEvents()
        }
    }
    }
}

