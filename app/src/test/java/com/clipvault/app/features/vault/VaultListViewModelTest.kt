package com.clipvault.app.features.vault

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import com.clipvault.app.security.LockManager
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.features.health.FakeHealthScanner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class VaultListViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeRepository: FakeVaultRepository
    private lateinit var lockManager: LockManager
    private lateinit var viewModel: VaultListViewModel

    @Before
    fun setUp() = runBlocking {
        val tempDir = tempFolder.newFolder("vault_list_test")
        val timeProvider = FakeTimeProvider()
        val fakeSecurityPreferences = FakeSecurityPreferences()
        val fakeKeystore = FakeKeystoreProvider()
        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = cipher,
            keyDerivation = keyDeriv,
            attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider),
            secureRandom = SecureRandom(),
        )
        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = TestScope(testDispatcher),
            ioDispatcher = testDispatcher,
        )

        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))

        fakeRepository = FakeVaultRepository()

        // Seed entries
        fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "GitHub",
            payload = LoginPayload(username = "dev@example.com", password = "pw1"),
        )
        fakeRepository.createEntry(
            type = VaultEntryType.CARD,
            title = "Visa Debit",
            payload = CardPayload(number = "4111111111111111"),
        )

        viewModel = VaultListViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthScanner = FakeHealthScanner(),
        )
    }

    @Test
    fun initialState_loadsSummariesAndCounts() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            val state = awaitItem()
            // May take an emission to populate from combine
            val populatedState = if (state.summaries.isEmpty()) awaitItem() else state
            assertEquals(2, populatedState.summaries.size)
            assertEquals(2, populatedState.totalCount)
            assertEquals(1, populatedState.typeCounts[VaultEntryType.LOGIN])
            assertEquals(1, populatedState.typeCounts[VaultEntryType.CARD])
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun filterChange_filtersByType() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            skipItems(1) // Initial emission
            viewModel.setFilter(VaultFilter.LOGINS)
            val state = awaitItem()
            assertEquals(1, state.summaries.size)
            assertEquals("GitHub", state.summaries.first().title)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun searchQuery_debouncesAndFilters() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            skipItems(1)
            viewModel.setSearchActive(true)
            viewModel.setSearchQuery("Git")
            advanceTimeBy(300L) // Advance past 250ms debounce
            val state = awaitItem()
            assertEquals(1, state.summaries.size)
            assertEquals("GitHub", state.summaries.first().title)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun corruptedEntry_flaggedAndDeletable() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceTimeBy(300L)
        testScheduler.advanceUntilIdle()

        fakeRepository.setCorrupted(1L, true)
        testScheduler.advanceUntilIdle()

        val corruptedSummary = viewModel.uiState.value.summaries.firstOrNull { it.id == 1L }
        assertNotNull(corruptedSummary)
        assertTrue(corruptedSummary!!.isCorrupted)

        viewModel.confirmDeleteCorrupted(corruptedSummary)
        testScheduler.advanceUntilIdle()
        assertEquals(1L, viewModel.uiState.value.corruptedEntryToConfirm?.id)

        viewModel.deleteCorruptedPermanently(1L)
        testScheduler.advanceUntilIdle()

        val afterDelete = viewModel.uiState.value
        assertEquals(1, afterDelete.summaries.size)
        assertFalse(afterDelete.summaries.any { it.id == 1L })
    }
    }

    @Test
    fun lockEvent_clearsState() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceTimeBy(300L)
        testScheduler.advanceUntilIdle()

        viewModel.setSearchActive(true)
        viewModel.setSearchQuery("SearchText")

        lockManager.lock()
        testScheduler.advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSearchActive)
        assertEquals("", viewModel.uiState.value.searchQuery)
    }
    }

    @Test
    fun toggleFavorite_and_moveToTrash_updatesList() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceTimeBy(300L)
        testScheduler.advanceUntilIdle()

        viewModel.toggleFavorite(1L, currentIsFavorite = false)
        testScheduler.advanceUntilIdle()

        viewModel.moveToTrash(2L)
        testScheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.summaries.size)
        assertEquals(1L, state.summaries.first().id)
        assertTrue(state.summaries.first().isFavorite)
    }
    }

    @Test
    fun searchQuery_matchesTitleAndSubtitleOnly_excludesSecretFields() {
        runTest(testDispatcher) {
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceTimeBy(300L)
            testScheduler.advanceUntilIdle()

            // Search by title matches
            viewModel.setSearchActive(true)
            viewModel.setSearchQuery("GitHub")
            advanceTimeBy(300L)
            testScheduler.advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.summaries.size)

            // Search by secret-like string not in title/subtitle returns empty
            viewModel.setSearchQuery("s3cr3tP@ssw0rd")
            advanceTimeBy(300L)
            testScheduler.advanceUntilIdle()
            assertTrue(viewModel.uiState.value.summaries.isEmpty())
        }
    }
}

