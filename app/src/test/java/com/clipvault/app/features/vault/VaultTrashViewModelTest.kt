package com.clipvault.app.features.vault

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultSession
import com.clipvault.app.security.LockManager
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.TrashRetention
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class VaultTrashViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeRepository: FakeVaultRepository
    private lateinit var fakeRetention: FakeRetentionPreferences
    private lateinit var lockManager: LockManager
    private lateinit var viewModel: VaultTrashViewModel

    @Before
    fun setUp() = runBlocking {
        val tempDir = tempFolder.newFolder("vault_trash_test")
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

        fakeRetention = FakeRetentionPreferences()
        fakeRepository = FakeVaultRepository()

        // Create and trash an entry
        val createResult = fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Trash Item",
            payload = LoginPayload(username = "trashed@example.com"),
        )
        val id = (createResult as VaultResult.Success).data
        fakeRepository.moveToTrash(listOf(id))

        viewModel = VaultTrashViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            retentionPreferences = fakeRetention,
        )
    }

    @Test
    fun observeTrash_and_retention() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.trashedSummaries.size)
        assertEquals("Trash Item", state.trashedSummaries.first().title)
        assertEquals(TrashRetention.DAYS_30, state.trashRetention)
    }
    }

    @Test
    fun restore_movesItemOutOfTrash() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.trashedSummaries.size)
        val id = viewModel.uiState.value.trashedSummaries.first().id

        viewModel.restore(id)
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.uiState.value.trashedSummaries.isEmpty())
    }
    }

    @Test
    fun deletePermanently_flowWithDialog() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        val summary = viewModel.uiState.value.trashedSummaries.first()

        viewModel.promptDeletePermanently(summary)
        testScheduler.advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.itemToDeletePermanently)

        viewModel.confirmDeletePermanently(summary.id)
        testScheduler.advanceUntilIdle()
        assertNull(viewModel.uiState.value.itemToDeletePermanently)
        assertTrue(viewModel.uiState.value.trashedSummaries.isEmpty())
    }
    }

    @Test
    fun emptyTrash_flowWithConfirmation() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        viewModel.promptEmptyTrash()
        testScheduler.advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showEmptyTrashConfirmation)

        viewModel.confirmEmptyTrash()
        testScheduler.advanceUntilIdle()
        assertFalse(viewModel.uiState.value.showEmptyTrashConfirmation)
        assertTrue(viewModel.uiState.value.trashedSummaries.isEmpty())
    }
    }

    @Test
    fun lockEvent_clearsPromptState() {
        runTest(testDispatcher) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        testScheduler.advanceUntilIdle()

        viewModel.promptEmptyTrash()
        testScheduler.advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showEmptyTrashConfirmation)

        lockManager.lock()
        testScheduler.advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showEmptyTrashConfirmation)
    }
    }
}

