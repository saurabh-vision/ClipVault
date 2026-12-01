package com.clipvault.app.features.importer

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.data.local.TransactionRunner
import com.clipvault.app.features.folders.FakeFolderRepository
import com.clipvault.app.features.folders.Folder
import com.clipvault.app.features.folders.FolderColors
import com.clipvault.app.features.folders.FolderIcons
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.totp.Base32Codec
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.FakeVaultRepository
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultError
import com.clipvault.app.features.vault.VaultPayload
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class ImportServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private lateinit var vaultRepo: FakeVaultRepository
    private lateinit var folderRepo: FakeFolderRepository
    private lateinit var lockManager: LockManager
    private lateinit var appScope: CoroutineScope
    private lateinit var totpEngine: TotpEngine
    private lateinit var timeProvider: FakeTimeProvider

    @Before
    fun setUp() {
        val dispatcher = mainDispatcherRule.testDispatcher
        appScope = CoroutineScope(SupervisorJob() + dispatcher)
        timeProvider = FakeTimeProvider(currentTimeMillis = 1_700_000_000_000L)
        vaultRepo = FakeVaultRepository()
        folderRepo = FakeFolderRepository()
        val cipher = JcaAesGcmCipher()
        val kdf = DefaultKeyDerivation()
        val storageDir = tempFolder.newFolder("vault_storage")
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
        lockManager.onUnlocked(VaultSession(SecretBytes(ByteArray(32) { 1 }), cipher, kdf))
        totpEngine = TotpEngine(timeProvider)
    }

    @After
    fun tearDown() {
        lockManager.cancel()
        appScope.cancel()
    }

    @Test
    fun `deduplicates on skip and creates duplicates when import all selected`() {
        runTest {
        val chromeCsv = """
            name,url,username,password,note
            GitHub,https://github.com,octocat,synth-Pass#1,Work account
            GitLab,https://gitlab.com,octocat,synth-Pass#2,Alt account
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val service = createService(vaultRepo, folderRepo)
        val firstAnalyze = service.analyzeStream(
            streamOpener = { ByteArrayInputStream(chromeCsv) },
        ) as ImportAnalyzeOutcome.Ready
        assertEquals(2, firstAnalyze.session.preview.totalImportableCount)

        val firstRes = service.executeImport(firstAnalyze.session, ImportOptions())
            as ImportServiceResult.Success
        assertEquals(2, firstRes.data.totalImported)

        val secondAnalyze = service.analyzeStream(
            streamOpener = { ByteArrayInputStream(chromeCsv) },
            options = ImportOptions(duplicatesPolicy = DuplicatesPolicy.SKIP),
        ) as ImportAnalyzeOutcome.Ready
        assertEquals(2, secondAnalyze.session.preview.duplicateCount)
        assertEquals(0, secondAnalyze.session.preview.totalImportableCount)

        val importAllAnalyze = service.rebuildPreview(
            secondAnalyze.session,
            ImportOptions(duplicatesPolicy = DuplicatesPolicy.IMPORT_ALL),
        ) as ImportAnalyzeOutcome.Ready
        assertEquals(0, importAllAnalyze.session.preview.duplicateCount)
        assertEquals(2, importAllAnalyze.session.preview.totalImportableCount)

        val secondRes = service.executeImport(
            importAllAnalyze.session,
            ImportOptions(duplicatesPolicy = DuplicatesPolicy.IMPORT_ALL),
        ) as ImportServiceResult.Success
        assertEquals(2, secondRes.data.totalImported)
        assertEquals(4, (vaultRepo.observeSummaries().first() as VaultResult.Success).data.size)
    }
    }

    @Test
    fun `reuses existing folder case insensitively and places 50 cap overflow at root`() {
        runTest {
        val existingWork = folderRepo.createFolder(
            FolderScope.VAULT,
            "Work",
            FolderIcons.DEFAULT_KEY,
            FolderColors.DEFAULT_HEX,
        ).getOrThrow()
        for (i in 2..50) {
            folderRepo.createFolder(
                FolderScope.VAULT,
                "Existing$i",
                FolderIcons.DEFAULT_KEY,
                FolderColors.DEFAULT_HEX,
            ).getOrThrow()
        }

        val bwJson = """
            {
              "encrypted": false,
              "folders": [
                { "id": "f1", "name": "work" },
                { "id": "f2", "name": "BrandNewOverflow" }
              ],
              "items": [
                { "type": 1, "folderId": "f1", "name": "Reused", "login": { "username": "u1", "password": "p1" } },
                { "type": 1, "folderId": "f2", "name": "RootFallback", "login": { "username": "u2", "password": "p2" } }
              ]
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val service = createService(vaultRepo, folderRepo)
        val analyze = service.analyzeStream({ ByteArrayInputStream(bwJson) }) as ImportAnalyzeOutcome.Ready
        assertEquals(1, analyze.session.preview.existingFolderReusedCount)
        assertEquals(1, analyze.session.preview.folderCapOverflowCount)

        val summary = (service.executeImport(analyze.session, ImportOptions()) as ImportServiceResult.Success).data
        assertEquals(2, summary.totalImported)
        assertEquals(0, summary.foldersCreated)
        assertEquals(1, summary.foldersOverflowCount)

        val entries = (vaultRepo.observeSummaries().first() as VaultResult.Success).data
        val reusedEntry = entries.first { it.title == "Reused" }
        val overflowEntry = entries.first { it.title == "RootFallback" }
        assertEquals(existingWork.id, reusedEntry.folderId)
        assertNull(overflowEntry.folderId)
    }
    }

    @Test
    fun `migration attaches single no totp match creates on multiple or existing totp`() {
        runTest {
        val idAttach = (
            vaultRepo.createEntry(
                VaultEntryType.LOGIN,
                "GitHub",
                LoginPayload(
                    username = "attach@example.com",
                    password = "existing-pass",
                    urls = listOf("https://github.com"),
                ),
            ) as VaultResult.Success
            ).data
        val existingTotpSecret = "JBSWY3DPEHPK3PXP"
        val idKeepProtected = (
            vaultRepo.createEntry(
                VaultEntryType.LOGIN,
                "ProtectedService",
                LoginPayload(
                    username = "keep@example.com",
                    password = "keep-pass",
                    totpSecret = existingTotpSecret,
                    totpConfig = TotpConfig(),
                ),
            ) as VaultResult.Success
            ).data
        // Two matching entries for "Ambiguous"
        vaultRepo.createEntry(
            VaultEntryType.LOGIN,
            "Ambiguous",
            LoginPayload(username = "dup@example.com", password = "p1"),
        )
        vaultRepo.createEntry(
            VaultEntryType.LOGIN,
            "Ambiguous",
            LoginPayload(username = "dup@example.com", password = "p2"),
        )

        val s1 = "12345678901234567890".toByteArray(StandardCharsets.US_ASCII)
        val s2 = "ABCDEFGHIJKLMNOPQRST".toByteArray(StandardCharsets.US_ASCII)
        val s3 = "09876543210987654321".toByteArray(StandardCharsets.US_ASCII)
        val s4 = "ZZZZZZZZZZZZZZZZZZZZ".toByteArray(StandardCharsets.US_ASCII)
        val migration = buildSingleMigrationUri(
            listOf(
                Triple(s1, "GitHub:attach@example.com", "GitHub"),
                Triple(s2, "ProtectedService:keep@example.com", "ProtectedService"),
                Triple(s3, "Ambiguous:dup@example.com", "Ambiguous"),
                Triple(s4, "BrandNew:solo@example.com", "BrandNew"),
            ),
        )

        val service = createService(vaultRepo, folderRepo)
        val analyze = service.analyzeMigrationText(migration) as ImportAnalyzeOutcome.Ready
        assertEquals(1, analyze.session.preview.totpAttachCount)
        assertEquals(3, analyze.session.preview.totpCreateNewCount)

        val res = (service.executeImport(analyze.session, ImportOptions()) as ImportServiceResult.Success).data
        assertEquals(1, res.totpAttached)
        assertEquals(3, res.totpCreated)

        val attached = (vaultRepo.getEntry(idAttach) as VaultResult.Success).data.payload as LoginPayload
        assertEquals(Base32Codec.encode(s1, pad = false), attached.totpSecret)
        assertEquals("existing-pass", attached.password)

        val protected = (vaultRepo.getEntry(idKeepProtected) as VaultResult.Success).data.payload as LoginPayload
        assertEquals(existingTotpSecret, protected.totpSecret)
    }
    }

    @Test
    fun `rolls back entire transaction atomically when write fails mid import`() {
        runTest {
        val chromeCsv = """
            name,url,username,password,note
            First,https://first.example,u1,p1,n1
            Second,https://second.example,u2,p2,n2
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val rollbackRecorder = RollbackRecordingHarness(vaultRepo, folderRepo)
        val failingVault = rollbackRecorder.wrapVaultWithFailureOnCreate(failAtCount = 2)
        val service = ImportService(
            vaultRepository = failingVault,
            folderRepository = rollbackRecorder.folderProxy,
            transactionRunner = rollbackRecorder.transactionRunner,
            lockManager = lockManager,
            totpEngine = totpEngine,
            ioDispatcher = mainDispatcherRule.testDispatcher,
            defaultDispatcher = mainDispatcherRule.testDispatcher,
        )

        val analyze = service.analyzeStream({ ByteArrayInputStream(chromeCsv) }) as ImportAnalyzeOutcome.Ready
        val result = service.executeImport(analyze.session, ImportOptions())
        assertTrue(result is ImportServiceResult.Failure)

        val remaining = (vaultRepo.observeSummaries().first() as VaultResult.Success).data
        assertEquals(0, remaining.size)
        assertEquals(0, folderRepo.observeFolders(FolderScope.VAULT).first().size)
    }
    }

    @Test
    fun `aborts and rolls back cleanly when vault locks mid import`() {
        runTest {
        val csv = buildString {
            appendLine("name,url,username,password,note")
            repeat(30) { idx -> appendLine("Site$idx,https://s$idx.example,u$idx,p$idx,") }
        }.toByteArray(StandardCharsets.UTF_8)

        val rollbackRecorder = RollbackRecordingHarness(vaultRepo, folderRepo)
        val lockingVault = object : VaultRepository by rollbackRecorder.vaultProxy {
            var writes = 0
            override suspend fun createEntry(
                type: VaultEntryType,
                title: String,
                payload: VaultPayload,
                folderId: Long?,
            ): VaultResult<Long> {
                writes++
                if (writes == 20) {
                    lockManager.lock()
                }
                return rollbackRecorder.vaultProxy.createEntry(type, title, payload, folderId)
            }
        }

        val service = ImportService(
            vaultRepository = lockingVault,
            folderRepository = rollbackRecorder.folderProxy,
            transactionRunner = rollbackRecorder.transactionRunner,
            lockManager = lockManager,
            totpEngine = totpEngine,
            ioDispatcher = mainDispatcherRule.testDispatcher,
            defaultDispatcher = mainDispatcherRule.testDispatcher,
        )
        val analyze = service.analyzeStream({ ByteArrayInputStream(csv) }) as ImportAnalyzeOutcome.Ready
        val result = service.executeImport(analyze.session, ImportOptions())
        assertEquals(ImportServiceResult.Locked, result)
        assertEquals(0, (vaultRepo.observeSummaries().first() as VaultResult.Success).data.size)
    }
    }

    private fun createService(vault: VaultRepository, folders: FolderRepository): ImportService =
        ImportService(
            vaultRepository = vault,
            folderRepository = folders,
            transactionRunner = object : TransactionRunner {
                override suspend fun <R> inTransaction(block: suspend () -> R): R = block()
            },
            lockManager = lockManager,
            totpEngine = totpEngine,
            ioDispatcher = mainDispatcherRule.testDispatcher,
            defaultDispatcher = mainDispatcherRule.testDispatcher,
        )

    private fun buildSingleMigrationUri(entries: List<Triple<ByteArray, String, String>>): String {
        val payload = ByteArrayOutputStream()
        for ((secret, name, issuer) in entries) {
            val item = ByteArrayOutputStream()
            writeProtoBytes(item, 1, secret)
            writeProtoBytes(item, 2, name.toByteArray(StandardCharsets.UTF_8))
            writeProtoBytes(item, 3, issuer.toByteArray(StandardCharsets.UTF_8))
            writeProtoVarint(item, 4, 1L)
            writeProtoVarint(item, 5, 1L)
            writeProtoVarint(item, 6, 2L)
            writeProtoBytes(payload, 1, item.toByteArray())
        }
        writeProtoVarint(payload, 2, 1L)
        return "otpauth-migration://offline?data=" +
            Base64.getEncoder().encodeToString(payload.toByteArray())
    }

    private fun writeProtoBytes(out: ByteArrayOutputStream, field: Int, data: ByteArray) {
        writeRawVarint(out, ((field shl 3) or 2).toLong())
        writeRawVarint(out, data.size.toLong())
        out.write(data)
    }

    private fun writeProtoVarint(out: ByteArrayOutputStream, field: Int, value: Long) {
        writeRawVarint(out, ((field shl 3) or 0).toLong())
        writeRawVarint(out, value)
    }

    private fun writeRawVarint(out: ByteArrayOutputStream, v0: Long) {
        var v = v0
        while ((v and 0x7FL.inv()) != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private class RollbackRecordingHarness(
        private val realVault: VaultRepository,
        private val realFolders: FolderRepository,
    ) {
        private val createdEntryIds = mutableListOf<Long>()
        private val createdFolderIds = mutableListOf<Long>()
        private val updatedOriginals = mutableMapOf<Long, VaultEntry>()

        val vaultProxy: VaultRepository = object : VaultRepository by realVault {
            override suspend fun createEntry(
                type: VaultEntryType,
                title: String,
                payload: VaultPayload,
                folderId: Long?,
            ): VaultResult<Long> {
                val res = realVault.createEntry(type, title, payload, folderId)
                if (res is VaultResult.Success) createdEntryIds.add(res.data)
                return res
            }

            override suspend fun updateEntry(entry: VaultEntry): VaultResult<Unit> {
                if (entry.id !in updatedOriginals) {
                    (realVault.getEntry(entry.id, markUsed = false) as? VaultResult.Success)
                        ?.let { updatedOriginals[entry.id] = it.data }
                }
                return realVault.updateEntry(entry)
            }
        }

        val folderProxy: FolderRepository = object : FolderRepository by realFolders {
            override suspend fun createFolder(
                scope: FolderScope,
                name: String,
                iconKey: String,
                colorHex: String,
            ): Result<Folder> {
                val res = realFolders.createFolder(scope, name, iconKey, colorHex)
                res.getOrNull()?.let { createdFolderIds.add(it.id) }
                return res
            }
        }

        fun wrapVaultWithFailureOnCreate(failAtCount: Int): VaultRepository {
            var count = 0
            return object : VaultRepository by vaultProxy {
                override suspend fun createEntry(
                    type: VaultEntryType,
                    title: String,
                    payload: VaultPayload,
                    folderId: Long?,
                ): VaultResult<Long> {
                    count++
                    if (count >= failAtCount) {
                        return VaultResult.Failure(VaultError.StorageError())
                    }
                    return vaultProxy.createEntry(type, title, payload, folderId)
                }
            }
        }

        val transactionRunner = object : TransactionRunner {
            override suspend fun <R> inTransaction(block: suspend () -> R): R {
                createdEntryIds.clear()
                createdFolderIds.clear()
                updatedOriginals.clear()
                return try {
                    block()
                } catch (t: Throwable) {
                    if (createdEntryIds.isNotEmpty()) {
                        realVault.deletePermanently(createdEntryIds.toList())
                    }
                    updatedOriginals.values.forEach { realVault.updateEntry(it) }
                    createdFolderIds.forEach { realFolders.deleteFolder(it) }
                    throw t
                }
            }
        }
    }
}

