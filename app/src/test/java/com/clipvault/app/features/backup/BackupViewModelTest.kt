package com.clipvault.app.features.backup

import android.net.Uri
import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeBackupPreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.dao.FakeVaultDao
import com.clipvault.app.features.vault.FakeVaultRepository
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.PassphraseStrength
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LargeClass", "LongMethod")
class BackupViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var clipDao: FakeClipDao
    private lateinit var vaultDao: FakeVaultDao
    private lateinit var vaultRepository: FakeVaultRepository
    private lateinit var backupPreferences: FakeBackupPreferences
    private lateinit var lockManager: LockManager
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var backupService: FakeBackupService
    private lateinit var testScope: TestScope
    private lateinit var viewModel: BackupViewModel

    @Before
    fun setUp() {
        val tempDir = tempFolder.newFolder("backup_vm_test")
        timeProvider = FakeTimeProvider()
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

        testScope = TestScope(testDispatcher)
        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = testScope,
            ioDispatcher = testDispatcher,
        )

        clipDao = FakeClipDao()
        vaultDao = FakeVaultDao()
        vaultRepository = FakeVaultRepository()
        backupPreferences = FakeBackupPreferences()
        backupService = FakeBackupService()

        viewModel = BackupViewModel(
            backupService = backupService,
            lockManager = lockManager,
            clipDao = clipDao,
            vaultRepository = vaultRepository,
        )
    }

    private fun unlockVault() {
        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))
        vaultRepository.isLocked = false
    }

    @Test
    fun initialState_reflectsLockState() {
        runTest(testDispatcher) {
        viewModel.exportUiState.test {
            val state = awaitItem()
            assertFalse(state.isVaultUnlocked)
            assertFalse(state.canExport)
        }
    }
    }

    @Test
    fun exportOptions_toggleUpdatesState() {
        runTest(testDispatcher) {
        val initial = viewModel.exportUiState.value.options
        assertTrue(initial.includeClips)
        assertTrue(initial.includeVault)

        viewModel.onExportOptionsChanged(initial.copy(includeClips = false))
        assertEquals(false, viewModel.exportUiState.value.options.includeClips)
    }
    }

    @Test
    fun passphraseInput_computesStrengthAndEnablesCanExportWhenMatchingAndAcknowledged() {
        runTest(testDispatcher) {
        unlockVault()
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onExportPassphraseChanged("correct-horse-battery-staple")
        val strength = viewModel.exportUiState.value.strengthResult
        assertNotNull(strength)
        assertEquals(PassphraseStrength.FAIR, strength?.strength)

        // Mismatched confirmation should disable export
        viewModel.onExportConfirmPassphraseChanged("different-passphrase")
        assertFalse(viewModel.exportUiState.value.canExport)

        // Matching confirmation but unacknowledged should disable export
        viewModel.onExportConfirmPassphraseChanged("correct-horse-battery-staple")
        assertFalse(viewModel.exportUiState.value.canExport)

        // Acknowledged enables export
        viewModel.onAcknowledgementChanged(true)
        assertTrue(viewModel.exportUiState.value.canExport)
    }
    }

    @Test
    fun startExport_success_wipesPassphraseAndSetsMetadata() {
        runTest(testDispatcher) {
        unlockVault()
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onExportPassphraseChanged("correct-horse-battery-staple")
        viewModel.onExportConfirmPassphraseChanged("correct-horse-battery-staple")
        viewModel.onAcknowledgementChanged(true)

        var successCallbackCalled = false
        viewModel.startExport(
            outputStreamOpener = { ByteArrayOutputStream() },
            verifyInputStreamOpener = { ByteArrayInputStream(ByteArray(0)) },
            onSuccess = { successCallbackCalled = true },
        )

        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exportUiState.value
        assertFalse(state.isExporting)
        assertEquals("", state.passphrase)
        assertEquals("", state.confirmPassphrase)
        assertNotNull(state.exportMetadata)
        assertTrue(successCallbackCalled)
    }
    }

    @Test
    fun startExport_failure_setsErrorMessage() {
        runTest(testDispatcher) {
        unlockVault()
        testDispatcher.scheduler.advanceUntilIdle()

        backupService.exportResult = BackupResult.Failure(BackupError.VaultLocked)

        viewModel.onExportPassphraseChanged("correct-horse-battery-staple")
        viewModel.onExportConfirmPassphraseChanged("correct-horse-battery-staple")
        viewModel.onAcknowledgementChanged(true)

        viewModel.startExport(
            outputStreamOpener = { ByteArrayOutputStream() },
            verifyInputStreamOpener = { ByteArrayInputStream(ByteArray(0)) },
        )

        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.exportUiState.value
        assertFalse(state.isExporting)
        assertNotNull(state.errorMessage)
    }
    }

    @Test
    fun restoreFlow_fileSelected_movesToEnterPassphrase() {
        runTest(testDispatcher) {
        val dummyUri = Uri.EMPTY
        viewModel.onFileSelected(dummyUri, "test.cvbak", 2048L)

        val state = viewModel.restoreUiState.value
        assertEquals(RestoreStep.ENTER_PASSPHRASE, state.step)
        assertEquals("test.cvbak", state.selectedFileName)
        assertEquals(2048L, state.selectedFileSize)
    }
    }

    @Test
    fun restoreFlow_unlockAndPreview_successMovesToPreview() {
        runTest(testDispatcher) {
        unlockVault()
        testDispatcher.scheduler.advanceUntilIdle()

        val dummyUri = Uri.EMPTY
        viewModel.onFileSelected(dummyUri, "test.cvbak", 2048L)

        viewModel.onRestorePassphraseChanged("correct-horse-battery-staple")
        viewModel.unlockAndPreview(inputStreamOpener = { ByteArrayInputStream(ByteArray(0)) })

        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.restoreUiState.value
        assertEquals(RestoreStep.PREVIEW, state.step)
        assertNotNull(state.preview)
        assertEquals(5, state.preview?.clipCount)
        assertEquals(2, state.preview?.vaultCount)
        assertTrue(state.canRestore)
    }
    }

    @Test
    fun restoreFlow_unlockAndPreview_failureSetsError() {
        runTest(testDispatcher) {
        backupService.previewResult = BackupResult.Failure(BackupError.WrongPassphraseOrCorrupt)

        val dummyUri = Uri.EMPTY
        viewModel.onFileSelected(dummyUri, "test.cvbak", 2048L)

        viewModel.onRestorePassphraseChanged("wrong-passphrase")
        viewModel.unlockAndPreview(inputStreamOpener = { ByteArrayInputStream(ByteArray(0)) })

        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.restoreUiState.value
        assertEquals(RestoreStep.ENTER_PASSPHRASE, state.step)
        assertNotNull(state.errorMessage)
    }
    }

    @Test
    fun restoreFlow_mergeMode_executesDirectlyToCompleted() {
        runTest(testDispatcher) {
        unlockVault()
        testDispatcher.scheduler.advanceUntilIdle()

        val dummyUri = Uri.EMPTY
        viewModel.onFileSelected(dummyUri, "test.cvbak", 2048L)
        viewModel.onRestorePassphraseChanged("correct-horse-battery-staple")
        viewModel.unlockAndPreview(inputStreamOpener = { ByteArrayInputStream(ByteArray(0)) })
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onRestoreModeChanged(RestoreMode.MERGE)
        viewModel.requestStartRestore(inputStreamOpener = { ByteArrayInputStream(ByteArray(0)) })

        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.restoreUiState.value
        assertEquals(RestoreStep.COMPLETED, state.step)
        assertNotNull(state.summary)
        assertEquals(5, state.summary?.clipsAdded)
        assertEquals("", state.passphrase)
    }
    }

    @Test
    fun restoreFlow_replaceMode_showsConfirmDialogAndExecutesAfterConfirmation() {
        runTest(testDispatcher) {
        unlockVault()
        testDispatcher.scheduler.advanceUntilIdle()

        val dummyUri = Uri.EMPTY
        viewModel.onFileSelected(dummyUri, "test.cvbak", 2048L)
        viewModel.onRestorePassphraseChanged("correct-horse-battery-staple")
        viewModel.unlockAndPreview(inputStreamOpener = { ByteArrayInputStream(ByteArray(0)) })
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onRestoreModeChanged(RestoreMode.REPLACE)
        viewModel.requestStartRestore(inputStreamOpener = { ByteArrayInputStream(ByteArray(0)) })

        // Should show dialog, not restore yet
        assertTrue(viewModel.restoreUiState.value.showReplaceConfirmDialog)
        assertEquals(RestoreStep.PREVIEW, viewModel.restoreUiState.value.step)

        // Confirm dialog
        viewModel.onReplaceConfirmInputChanged("RESTORE")
        viewModel.confirmReplaceAndRestore(inputStreamOpener = { ByteArrayInputStream(ByteArray(0)) })

        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.restoreUiState.value
        assertFalse(state.showReplaceConfirmDialog)
        assertEquals(RestoreStep.COMPLETED, state.step)
        assertEquals(RestoreMode.REPLACE, backupService.lastRestoreMode)
    }
    }

    @Test
    fun restoreFlow_reset_clearsStateToPickFile() {
        runTest(testDispatcher) {
        val dummyUri = Uri.EMPTY
        viewModel.onFileSelected(dummyUri, "test.cvbak", 2048L)
        viewModel.onRestorePassphraseChanged("passphrase")

        viewModel.resetRestoreFlow()

        val state = viewModel.restoreUiState.value
        assertEquals(RestoreStep.PICK_FILE, state.step)
        assertNull(state.selectedFileUri)
        assertEquals("", state.passphrase)
    }
    }
}

