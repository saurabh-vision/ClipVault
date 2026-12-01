package com.clipvault.app.features.folders

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class FoldersViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var appScope: CoroutineScope
    private lateinit var lockManager: LockManager
    private lateinit var fakeRepository: FakeFolderRepository
    private lateinit var viewModel: FoldersViewModel

    @Before
    fun setUp() {
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
        val tempDir: File = tempFolder.newFolder("folders_vm_test")
        val timeProvider = FakeTimeProvider()
        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation(testDispatcher)
        val attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider)

        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = FakeKeystoreProvider(),
            aesGcmCipher = cipher,
            keyDerivation = keyDeriv,
            attemptLimiter = attemptLimiter,
            secureRandom = SecureRandom(),
        )

        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = FakeSecurityPreferences(),
            timeProvider = timeProvider,
            scope = appScope,
            ioDispatcher = testDispatcher,
        )

        fakeRepository = FakeFolderRepository()

        viewModel = FoldersViewModel(
            folderRepository = fakeRepository,
            lockManager = lockManager,
        )
    }

    @After
    fun tearDown() {
        lockManager.cancel()
        appScope.cancel()
    }

    private fun unlockVault() {
        val testVmkBytes = ByteArray(32) { 0x42 }
        val secretVmk = SecretBytes.wrapAndWipeSource(testVmkBytes)
        val session = VaultSession(secretVmk, JcaAesGcmCipher(), DefaultKeyDerivation(testDispatcher))
        lockManager.onUnlocked(session)
    }

    @Test
    fun initialState_defaultsToClipsScope() {
        runTest {
        viewModel.uiState.test {
            val state = awaitItem()
            assertEquals(FolderScope.CLIPS, state.selectedScope)
            assertFalse(state.isEditorOpen)
            assertNull(state.editingFolder)
            assertNull(state.deleteCandidate)
        }
    }
    }

    @Test
    fun selectScope_switchesActiveScope() {
        runTest {
        viewModel.uiState.test {
            awaitItem()
            viewModel.selectScope(FolderScope.TEMPLATES)
            val updated = awaitItem()
            assertEquals(FolderScope.TEMPLATES, updated.selectedScope)
        }
    }
    }

    @Test
    fun openCreateEditor_and_saveFolder_createsFolderAndDismissesEditor() {
        runTest {
        viewModel.uiState.test {
            awaitItem()

            viewModel.openCreateEditor()
            val stateEditorOpen = awaitItem()
            assertTrue(stateEditorOpen.isEditorOpen)
            assertNull(stateEditorOpen.editingFolder)

            viewModel.saveFolder(name = "Work Stuff", iconKey = "work", colorHex = "#1E88E5")
            val stateSaved = awaitItem()
            assertFalse(stateSaved.isEditorOpen)
            assertEquals(1, stateSaved.folders.size)
            assertEquals("Work Stuff", stateSaved.folders[0].folder.name)
        }
    }
    }

    @Test
    fun openEditEditor_and_saveFolder_updatesFolderAndDismissesEditor() {
        runTest {
        val folder = fakeRepository.createFolder(FolderScope.CLIPS, "Original", "folder", "#1E88E5").getOrThrow()

        viewModel.uiState.test {
            var state = awaitItem()
            if (state.folders.isEmpty()) {
                state = awaitItem()
            }

            viewModel.openEditEditor(folder)
            val stateEditorOpen = awaitItem()
            assertTrue(stateEditorOpen.isEditorOpen)
            assertEquals(folder.id, stateEditorOpen.editingFolder?.id)

            viewModel.saveFolder(name = "Updated Name", iconKey = "star", colorHex = "#FB8C00")
            val stateSaved = awaitItem()
            assertFalse(stateSaved.isEditorOpen)
            assertEquals(1, stateSaved.folders.size)
            assertEquals("Updated Name", stateSaved.folders[0].folder.name)
            assertEquals("star", stateSaved.folders[0].folder.iconKey)
        }
    }
    }

    @Test
    fun requestDelete_and_confirmDelete_removesFolder() {
        runTest {
        val folder = fakeRepository.createFolder(FolderScope.CLIPS, "To Delete", "folder", "#1E88E5").getOrThrow()
        fakeRepository.setItemCount(folder.id, 5)

        viewModel.uiState.test {
            var initial = awaitItem()
            if (initial.folders.isEmpty()) {
                initial = awaitItem()
            }
            val folderWithCount = initial.folders.first { it.folder.id == folder.id }

            viewModel.requestDelete(folderWithCount)
            val candidateState = awaitItem()
            assertNotNull(candidateState.deleteCandidate)
            assertEquals(folder.id, candidateState.deleteCandidate?.folderWithCount?.folder?.id)

            viewModel.confirmDelete()
            var deletedState = awaitItem()
            if (deletedState.folders.any { it.folder.id == folder.id }) {
                deletedState = awaitItem()
            }
            assertNull(deletedState.deleteCandidate)
            assertTrue(deletedState.folders.none { it.folder.id == folder.id })
        }
    }
    }

    @Test
    fun moveUp_and_moveDown_reordersFolders() {
        runTest {
        val f1 = fakeRepository.createFolder(FolderScope.CLIPS, "Folder 1", "folder", "#1E88E5").getOrThrow()
        val f2 = fakeRepository.createFolder(FolderScope.CLIPS, "Folder 2", "folder", "#1E88E5").getOrThrow()

        viewModel.uiState.test {
            var initial = awaitItem()
            if (initial.folders.size < 2) {
                initial = awaitItem()
            }
            assertEquals(f1.id, initial.folders[0].folder.id)
            assertEquals(f2.id, initial.folders[1].folder.id)

            // Move Folder 2 up to index 0
            viewModel.moveUp(f2.id)
            val reordered = awaitItem()
            assertEquals(f2.id, reordered.folders[0].folder.id)
            assertEquals(f1.id, reordered.folders[1].folder.id)

            // Move Folder 2 down to index 1
            viewModel.moveDown(f2.id)
            val movedDown = awaitItem()
            assertEquals(f1.id, movedDown.folders[0].folder.id)
            assertEquals(f2.id, movedDown.folders[1].folder.id)
        }
    }
    }

    @Test
    fun vaultScope_whenLocked_masksFoldersAndCounts() {
        runTest {
        // Create a vault folder
        fakeRepository.createFolder(FolderScope.VAULT, "Banking", "lock", "#E53935")

        viewModel.uiState.test {
            awaitItem()
            viewModel.selectScope(FolderScope.VAULT)

            var lockedState = awaitItem()
            while (lockedState.selectedScope != FolderScope.VAULT) {
                lockedState = awaitItem()
            }
            assertTrue(lockedState.isVaultLocked)
            assertTrue("Vault folders must be empty when locked", lockedState.folders.isEmpty())
            assertEquals(0, lockedState.noFolderCount)

            // Unlock vault
            unlockVault()
            var unlockedState = awaitItem()
            while (unlockedState.isVaultLocked) {
                unlockedState = awaitItem()
            }
            assertFalse(unlockedState.isVaultLocked)
            assertEquals(1, unlockedState.folders.size)
            assertEquals("Banking", unlockedState.folders[0].folder.name)
        }
    }
    }
}

