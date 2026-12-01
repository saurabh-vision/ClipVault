package com.clipvault.app.features.importer

import androidx.lifecycle.SavedStateHandle
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.ImportPreferences
import com.clipvault.app.data.local.ImportUiDefaults
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.data.local.TransactionRunner
import com.clipvault.app.features.folders.FakeFolderRepository
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.FakeVaultRepository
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private lateinit var appScope: CoroutineScope
    private lateinit var lockManager: LockManager
    private lateinit var clipboardHelper: FakeClipboardHelper
    private lateinit var prefs: FakeImportPreferences
    private lateinit var docClient: FakeDocumentClient
    private lateinit var service: ImportService

    @Before
    fun setUp() {
        val dispatcher = mainDispatcherRule.testDispatcher
        appScope = CoroutineScope(SupervisorJob() + dispatcher)
        val timeProvider = FakeTimeProvider(currentTimeMillis = 1_700_000_000_000L)
        val cipher = JcaAesGcmCipher()
        val kdf = DefaultKeyDerivation()
        val storageDir = tempFolder.newFolder("vm_vault_storage")
        val keyManager = VaultKeyManager(
            storageDir = storageDir,
            keystoreProvider = FakeKeystoreProvider(),
            aesGcmCipher = cipher,
            keyDerivation = kdf,
            attemptLimiter = PassphraseAttemptLimiter(storageDir, timeProvider),
            secureRandom = SecureRandom(),
        )
        runBlocking {
            keyManager.createVault("MasterPass123!".toCharArray(), pbkdf2Iterations = 1_000)
        }
        lockManager = LockManager(
            vaultKeyManager = keyManager,
            securityPreferences = FakeSecurityPreferences(
                SecuritySettings(autoLockTimeout = AutoLockTimeout.MIN_5),
            ),
            timeProvider = timeProvider,
            scope = appScope,
            ioDispatcher = dispatcher,
        )
        lockManager.onUnlocked(VaultSession(SecretBytes(ByteArray(32) { 2 }), cipher, kdf))
        clipboardHelper = FakeClipboardHelper()
        prefs = FakeImportPreferences()
        docClient = FakeDocumentClient()
        service = ImportService(
            vaultRepository = FakeVaultRepository(),
            folderRepository = FakeFolderRepository(),
            transactionRunner = object : TransactionRunner {
                override suspend fun <R> inTransaction(block: suspend () -> R): R = block()
            },
            lockManager = lockManager,
            totpEngine = TotpEngine(timeProvider),
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )
    }

    @After
    fun tearDown() {
        lockManager.cancel()
        appScope.cancel()
    }

    @Test
    fun `process death sentinel triggers non secret reset banner cleanly`() {
        runTest {
        val handle = SavedStateHandle(mapOf(ImportViewModel.KEY_HAD_ACTIVE_SESSION to true))
        val vm = createViewModel(handle)
        advanceUntilIdle()

        assertEquals(ImportStep.CHOOSE_SOURCE, vm.uiState.value.step)
        assertEquals(ImportBanner.PROCESS_DEATH_RESET, vm.uiState.value.messageBanner)
        assertEquals(false, handle.get<Boolean>(ImportViewModel.KEY_HAD_ACTIVE_SESSION))
    }
    }

    @Test
    fun `explicit clipboard paste and migration parse clear sensitive input and lock wipes all`() {
        runTest {
        val vm = createViewModel(SavedStateHandle())
        advanceUntilIdle()

        vm.selectSource(ImportSource.GOOGLE_AUTHENTICATOR)
        vm.pasteMigrationFromClipboard()
        assertEquals(ImportBanner.CLIPBOARD_EMPTY, vm.uiState.value.messageBanner)

        val uri = buildSampleMigrationUri()
        clipboardHelper.currentClipText = uri
        vm.pasteMigrationFromClipboard()
        assertEquals(uri, vm.uiState.value.migrationTextInput)
        assertFalse(vm.uiState.value.toString().contains("data="))

        vm.analyzeMigrationInput()
        advanceUntilIdle()
        assertEquals(ImportStep.PREVIEW, vm.uiState.value.step)
        assertEquals("", vm.uiState.value.migrationTextInput)

        // Locking the vault wipes transient preview & resets cleanly
        lockManager.lock()
        advanceUntilIdle()
        assertEquals(ImportStep.CHOOSE_SOURCE, vm.uiState.value.step)
        assertNull(vm.uiState.value.preview)
    }
    }

    @Test
    fun `generic csv masks passwords in sample rows and delete degrades gracefully`() {
        runTest {
        val rawCsv = "Service,User,Pass\nExample,alex,SuperSecret123\n"
        docClient.files["content://test/generic.csv"] = FakeDoc(
            name = "generic.csv",
            bytes = rawCsv.toByteArray(StandardCharsets.UTF_8),
            supportsDelete = true,
            deleteResult = false,
        )

        val vm = createViewModel(SavedStateHandle())
        vm.selectSource(ImportSource.GENERIC_CSV)
        vm.onDocumentUriStringSelected("content://test/generic.csv")
        advanceUntilIdle()

        assertEquals(ImportStep.MAP_COLUMNS, vm.uiState.value.step)
        vm.updateColumnMapping(0, GenericFieldTarget.TITLE)
        vm.updateColumnMapping(1, GenericFieldTarget.USERNAME)
        vm.updateColumnMapping(2, GenericFieldTarget.PASSWORD)
        assertEquals(GenericCsvMapper.MASKED_PASSWORD, vm.uiState.value.maskedSampleRows[0][2])
        assertFalse(vm.uiState.value.maskedSampleRows.flatten().any { it.contains("SuperSecret123") })

        vm.confirmColumnMapping()
        advanceUntilIdle()
        assertEquals(ImportStep.PREVIEW, vm.uiState.value.step)

        vm.startImport()
        advanceUntilIdle()
        assertEquals(ImportStep.RESULT, vm.uiState.value.step)
        assertTrue(vm.uiState.value.canDeleteOriginalFile)

        vm.promptDeleteOriginalFile()
        assertTrue(vm.uiState.value.showDeleteFileConfirmDialog)
        vm.confirmDeleteOriginalFile()
        advanceUntilIdle()
        assertEquals(DeleteFileStatus.UNSUPPORTED_OR_FAILED, vm.uiState.value.deleteFileStatus)
    }
    }

    private fun createViewModel(handle: SavedStateHandle): ImportViewModel = ImportViewModel(
        importService = service,
        importPreferences = prefs,
        documentClient = docClient,
        clipboardHelper = clipboardHelper,
        lockManager = lockManager,
        ioDispatcher = mainDispatcherRule.testDispatcher,
        savedStateHandle = handle,
    )

    private fun buildSampleMigrationUri(): String {
        val item = ByteArrayOutputStream()
        writeBytes(item, 1, "12345678901234567890".toByteArray(StandardCharsets.US_ASCII))
        writeBytes(item, 2, "Demo:u@example.com".toByteArray(StandardCharsets.UTF_8))
        writeBytes(item, 3, "Demo".toByteArray(StandardCharsets.UTF_8))
        writeVarint(item, 4, 1L)
        writeVarint(item, 5, 1L)
        writeVarint(item, 6, 2L)
        val root = ByteArrayOutputStream()
        writeBytes(root, 1, item.toByteArray())
        return "otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(root.toByteArray())
    }

    private fun writeBytes(out: ByteArrayOutputStream, field: Int, data: ByteArray) {
        writeRawVarint(out, ((field shl 3) or 2).toLong())
        writeRawVarint(out, data.size.toLong())
        out.write(data)
    }

    private fun writeVarint(out: ByteArrayOutputStream, field: Int, v: Long) {
        writeRawVarint(out, ((field shl 3) or 0).toLong())
        writeRawVarint(out, v)
    }

    private fun writeRawVarint(out: ByteArrayOutputStream, v0: Long) {
        var v = v0
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private class FakeImportPreferences : ImportPreferences {
        private val flow = MutableStateFlow(ImportUiDefaults())
        override val defaults: Flow<ImportUiDefaults> = flow
        override val duplicatesPolicy: Flow<DuplicatesPolicy> = flow.map { it.duplicatesPolicy }
        override val createFolders: Flow<Boolean> = flow.map { it.createFolders }
        override val includeRecycleBin: Flow<Boolean> = flow.map { it.includeRecycleBin }

        override suspend fun setDuplicatesPolicy(policy: DuplicatesPolicy) {
            flow.value = flow.value.copy(duplicatesPolicy = policy)
        }

        override suspend fun setCreateFolders(enabled: Boolean) {
            flow.value = flow.value.copy(createFolders = enabled)
        }

        override suspend fun setIncludeRecycleBin(enabled: Boolean) {
            flow.value = flow.value.copy(includeRecycleBin = enabled)
        }
    }

    private data class FakeDoc(
        val name: String,
        val bytes: ByteArray,
        val supportsDelete: Boolean = false,
        val deleteResult: Boolean = false,
    )

    private class FakeDocumentClient : ImportDocumentClient {
        val files = mutableMapOf<String, FakeDoc>()

        override fun readMetadata(uriString: String): SelectedDocumentMeta {
            val doc = files[uriString] ?: return SelectedDocumentMeta()
            return SelectedDocumentMeta(doc.name, doc.bytes.size.toLong(), doc.supportsDelete)
        }

        override fun openInputStream(uriString: String): InputStream {
            val doc = requireNotNull(files[uriString])
            return ByteArrayInputStream(doc.bytes)
        }

        override fun deleteDocument(uriString: String): Boolean =
            files[uriString]?.deleteResult ?: false
    }
}

