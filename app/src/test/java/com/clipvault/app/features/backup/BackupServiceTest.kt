package com.clipvault.app.features.backup

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeBackupPreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.FakeTransactionRunner
import com.clipvault.app.data.local.dao.FakeFolderDao
import com.clipvault.app.data.local.dao.FakeTemplateDao
import com.clipvault.app.data.local.dao.FakeVaultDao
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.data.local.entity.FolderEntity
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.vault.CardPayload
import com.clipvault.app.features.vault.FakeVaultRepository
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.features.vault.WifiPayload
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LargeClass", "LongMethod")
class BackupServiceTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var clipDao: FakeClipDao
    private lateinit var vaultDao: FakeVaultDao
    private lateinit var templateDao: FakeTemplateDao
    private lateinit var folderDao: FakeFolderDao
    private lateinit var vaultRepository: FakeVaultRepository
    private lateinit var backupPreferences: FakeBackupPreferences
    private lateinit var lockManager: LockManager
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var backupFormat: BackupFormat
    private lateinit var backupService: DefaultBackupService
    private lateinit var testScope: TestScope

    private val defaultPassphrase = "correct-horse-battery-staple".toCharArray()

    private lateinit var preRestoreDir: File

    @Before
    fun setUp() {
        val tempDir = tempFolder.newFolder("backup_service_test")
        preRestoreDir = tempFolder.newFolder("pre_restore_test")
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
        templateDao = FakeTemplateDao()
        folderDao = FakeFolderDao()
        vaultRepository = FakeVaultRepository()
        backupPreferences = FakeBackupPreferences()

        val transactionRunner = FakeTransactionRunner(fakeVaultDao = vaultDao, fakeClipDao = clipDao)

        backupFormat = BackupFormat(keyDeriv, SecureRandom()).apply {
            minPbkdf2IterationsForTest = 1000
        }

        backupService = DefaultBackupService(
            backupFormat = backupFormat,
            clipDao = clipDao,
            vaultDao = vaultDao,
            vaultRepository = vaultRepository,
            templateDao = templateDao,
            folderDao = folderDao,
            transactionRunner = transactionRunner,
            lockManager = lockManager,
            backupPreferences = backupPreferences,
            timeProvider = timeProvider,
            ioDispatcher = testDispatcher,
            preRestoreDir = preRestoreDir,
        )
    }

    @After
    fun tearDown() {
        backupFormat.minPbkdf2IterationsForTest = BackupConstants.MIN_PBKDF2_ITERATIONS
    }

    private fun unlockVault() {
        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))
        vaultRepository.isLocked = false
    }

    private class TestByteStreams {
        var exportedBytes = ByteArray(0)
        val outputOpener: () -> OutputStream = {
            object : ByteArrayOutputStream() {
                override fun close() {
                    super.close()
                    exportedBytes = toByteArray()
                }
            }
        }
        val inputOpener: () -> InputStream = {
            ByteArrayInputStream(exportedBytes)
        }
    }

    @Test
    fun exportBackup_neitherClipsNorVault_failsWithMalformed() {
        runTest(testDispatcher) {
        val streams = TestByteStreams()
        val options = BackupExportOptions(
            includeClips = false,
            includeVault = false,
            includeTemplates = false,
        )

        val result = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = options,
        )

        assertTrue(result is BackupResult.Failure)
        assertTrue((result as BackupResult.Failure).error is BackupError.Malformed)
    }
    }

    @Test
    fun exportBackup_vaultIncludedWhenLocked_failsWithVaultLocked() {
        runTest(testDispatcher) {
        val streams = TestByteStreams()
        val options = BackupExportOptions(includeClips = true, includeVault = true)

        val result = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = options,
        )

        assertTrue(result is BackupResult.Failure)
        assertEquals(BackupError.VaultLocked, (result as BackupResult.Failure).error)
    }
    }

    @Test
    fun exportBackup_clipsOnlyWhenVaultLocked_succeeds() {
        runTest(testDispatcher) {
        val streams = TestByteStreams()
        clipDao.insert(
            ClipEntity(
                content = "Clip text",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Clip text")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )

        val options = BackupExportOptions(includeClips = true, includeVault = false)
        val result = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = options,
        )

        assertTrue(result is BackupResult.Success)
        val metadata = (result as BackupResult.Success).data
        assertEquals(1, metadata.clipCount)
        assertEquals(0, metadata.vaultCount)
    }
    }

    @Test
    fun exportBackup_bothClipsAndVault_createsValidBackupAndRecordsMetadata() {
        runTest(testDispatcher) {
        unlockVault()

        clipDao.insert(
            ClipEntity(
                content = "Clip one",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Clip one")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )

        vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "My Account",
            payload = LoginPayload(username = "alice", password = "secretPassword"),
        )

        val streams = TestByteStreams()
        val options = BackupExportOptions(includeClips = true, includeVault = true)

        val progressList = mutableListOf<BackupProgress>()
        val result = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = options,
            onProgress = { progressList.add(it) },
        )

        assertTrue(result is BackupResult.Success)
        val metadata = (result as BackupResult.Success).data
        assertEquals(1, metadata.clipCount)
        assertEquals(1, metadata.vaultCount)

        // Verifying progress stages were reported
        assertTrue(progressList.any { it.stage == BackupStage.ENCRYPTING })
        assertTrue(progressList.any { it.stage == BackupStage.VERIFYING })

        // Preview the generated backup
        val previewResult = backupService.previewBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            fileSizeBytes = streams.exportedBytes.size.toLong(),
        )
        assertTrue(previewResult is BackupResult.Success)
        val preview = (previewResult as BackupResult.Success).data
        assertEquals(1, preview.clipCount)
        assertEquals(1, preview.vaultCount)
        assertEquals(streams.exportedBytes.size.toLong(), preview.fileSizeBytes)
    }
    }

    @Test
    fun exportBackup_sensitiveExcluded_skipsSensitiveClips() {
        runTest(testDispatcher) {
        clipDao.insert(
            ClipEntity(
                content = "Public note",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Public note")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                isSensitive = false,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        clipDao.insert(
            ClipEntity(
                content = "Sensitive OTP",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Sensitive OTP")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                isSensitive = true,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )

        val streams = TestByteStreams()
        val options = BackupExportOptions(includeClips = true, includeVault = false, includeSensitiveClips = false)

        val result = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = options,
        )

        assertTrue(result is BackupResult.Success)
        assertEquals(1, (result as BackupResult.Success).data.clipCount)
    }
    }

    @Test
    fun exportBackup_trashExcluded_skipsDeletedClipsAndVault() {
        runTest(testDispatcher) {
        unlockVault()

        clipDao.insert(
            ClipEntity(
                content = "Active clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Active clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        clipDao.insert(
            ClipEntity(
                content = "Trashed clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Trashed clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                deletedAt = 1500L,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )

        val v1 = (vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Active Entry",
            payload = LoginPayload(username = "bob"),
        ) as VaultResult.Success).data

        val v2 = (vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Trashed Entry",
            payload = LoginPayload(username = "charlie"),
        ) as VaultResult.Success).data
        assertNotNull(v1)
        vaultRepository.moveToTrash(listOf(v2))

        val streams = TestByteStreams()
        val options = BackupExportOptions(includeClips = true, includeVault = true, includeTrash = false)

        val result = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = options,
        )

        assertTrue(result is BackupResult.Success)
        val data = (result as BackupResult.Success).data
        assertEquals(1, data.clipCount)
        assertEquals(1, data.vaultCount)
    }
    }

    @Test
    fun previewBackup_wrongPassphrase_returnsFailure() {
        runTest(testDispatcher) {
        val streams = TestByteStreams()
        clipDao.insert(
            ClipEntity(
                content = "Data",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Data")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )

        backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = BackupExportOptions(includeClips = true, includeVault = false),
        )

        val previewRes = backupService.previewBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = "wrong-passphrase".toCharArray(),
            fileSizeBytes = streams.exportedBytes.size.toLong(),
        )

        assertTrue(previewRes is BackupResult.Failure)
        assertEquals(BackupError.WrongPassphraseOrCorrupt, (previewRes as BackupResult.Failure).error)
    }
    }

    @Test
    fun restoreBackup_mergeClips_deduplicatesMergesFlagsAndRevives() {
        runTest(testDispatcher) {
        val streams = TestByteStreams()
        // Create backup with a clip
        clipDao.insert(
            ClipEntity(
                content = "Duplicate clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Duplicate clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                copyCount = 10,
                isPinned = true,
                isFavorite = false,
                createdAt = 1000L,
                updatedAt = 3000L,
            ),
        )
        clipDao.insert(
            ClipEntity(
                content = "Revived clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Revived clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 5000L,
                deletedAt = null,
            ),
        )

        backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = BackupExportOptions(includeClips = true, includeVault = false),
        )

        // Now mutate DB state to test merge
        clipDao.deleteAll()
        clipDao.insert(
            ClipEntity(
                content = "Duplicate clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Duplicate clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                copyCount = 2,
                isPinned = false,
                isFavorite = true,
                createdAt = 1000L,
                updatedAt = 2000L,
            ),
        )
        clipDao.insert(
            ClipEntity(
                content = "Revived clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Revived clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 4000L,
                deletedAt = 4500L, // Soft deleted before incoming 5000L updatedAt
            ),
        )

        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.MERGE,
            parts = RestoreParts(includeClips = true, includeVault = false),
        )

        assertTrue(restoreRes is BackupResult.Success)
        val summary = (restoreRes as BackupResult.Success).data
        assertEquals(2, summary.clipsMerged)
        assertEquals(0, summary.clipsAdded)

        val mergedDup = clipDao.findByHash(ContentHasher.sha256Hex(ContentHasher.normalize("Duplicate clip")))
        assertNotNull(mergedDup)
        assertEquals(10, mergedDup?.copyCount)
        assertTrue(mergedDup?.isPinned == true)
        assertTrue(mergedDup?.isFavorite == true)

        val revived = clipDao.findByHash(ContentHasher.sha256Hex(ContentHasher.normalize("Revived clip")))
        assertNotNull(revived)
        assertEquals(null, revived?.deletedAt)
    }
    }

    @Test
    fun restoreBackup_mergeClips_expiredClipsSkipped() {
        runTest(testDispatcher) {
        val streams = TestByteStreams()
        timeProvider.setTime(10_000L)

        clipDao.insert(
            ClipEntity(
                content = "Expired clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Expired clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 2000L,
                expiresAt = 5000L, // Already expired relative to now (10_000)
            ),
        )

        backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = BackupExportOptions(includeClips = true, includeVault = false),
        )

        clipDao.deleteAll()

        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.MERGE,
            parts = RestoreParts(includeClips = true, includeVault = false),
        )

        assertTrue(restoreRes is BackupResult.Success)
        val summary = (restoreRes as BackupResult.Success).data
        assertEquals(1, summary.expiredSkipped)
        assertEquals(0, summary.clipsAdded)
    }
    }

    @Test
    fun restoreBackup_mergeVault_skipsExactDuplicatesAndRenamesCollisions() {
        runTest(testDispatcher) {
        unlockVault()

        vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Google",
            payload = LoginPayload(username = "test@gmail.com", password = "originalPassword"),
        )
        vaultRepository.createEntry(
            type = VaultEntryType.WIFI,
            title = "HomeNet",
            payload = WifiPayload(ssid = "HomeNet", password = "wifiSecret"),
        )

        val streams = TestByteStreams()
        backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = BackupExportOptions(includeClips = false, includeVault = true),
        )

        // In active vault:
        // 1. HomeNet remains identical -> should be detected as exact duplicate and skipped.
        // 2. Google entry password changed -> title collision with different payload -> should be renamed to "Google (restored)".
        vaultRepository.clear()
        vaultDao.deleteAll()
        vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Google",
            payload = LoginPayload(username = "test@gmail.com", password = "changedPassword"),
        )
        vaultRepository.createEntry(
            type = VaultEntryType.WIFI,
            title = "HomeNet",
            payload = WifiPayload(ssid = "HomeNet", password = "wifiSecret"),
        )

        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.MERGE,
            parts = RestoreParts(includeClips = false, includeVault = true),
        )

        assertTrue(restoreRes is BackupResult.Success)
        val summary = (restoreRes as BackupResult.Success).data
        assertEquals(1, summary.vaultSkipped)
        assertEquals(1, summary.vaultRenamed)
        assertEquals(1, summary.vaultAdded)

        val searchRes = vaultRepository.search("Google (restored)")
        assertTrue(searchRes is VaultResult.Success)
        assertEquals(1, (searchRes as VaultResult.Success).data.size)
    }
    }

    @Test
    fun restoreBackup_replaceMode_clearsExistingDataBeforeRestoring() {
        runTest(testDispatcher) {
        unlockVault()

        clipDao.insert(
            ClipEntity(
                content = "Backup clip",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Backup clip")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        vaultRepository.createEntry(
            type = VaultEntryType.CARD,
            title = "Backup Card",
            payload = CardPayload(number = "4111222233334444"),
        )

        val streams = TestByteStreams()
        backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = BackupExportOptions(includeClips = true, includeVault = true),
        )

        // Populate database with unrelated data that should be wiped by REPLACE mode
        clipDao.deleteAll()
        clipDao.insert(
            ClipEntity(
                content = "Unrelated clip to be replaced",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Unrelated clip to be replaced")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 2000L,
                updatedAt = 2000L,
            ),
        )
        vaultDao.deleteAll()
        vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Unrelated Login to be replaced",
            payload = LoginPayload(username = "other"),
        )

        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.REPLACE,
            parts = RestoreParts(includeClips = true, includeVault = true),
        )

        assertTrue(restoreRes is BackupResult.Success)
        val summary = (restoreRes as BackupResult.Success).data
        assertEquals(1, summary.clipsAdded)
        assertEquals(1, summary.vaultAdded)

        val activeClips = clipDao.allClips
        assertEquals(1, activeClips.size)
        assertEquals("Backup clip", activeClips[0].content)
    }
    }

    @Test
    fun restoreBackup_vaultLocked_failsWithVaultLocked() {
        runTest(testDispatcher) {
        val streams = TestByteStreams()
        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.MERGE,
            parts = RestoreParts(includeClips = true, includeVault = true),
        )

        assertTrue(restoreRes is BackupResult.Failure)
        assertEquals(BackupError.VaultLocked, (restoreRes as BackupResult.Failure).error)
    }
    }

    @Test
    fun exportAndRestore_withTemplates_succeedsAndRestoresTemplates() {
        runTest(testDispatcher) {
        unlockVault()

        templateDao.insert(
            com.clipvault.app.data.local.entity.TemplateEntity(
                title = "Meeting Template",
                body = "Meeting with {Client} on {Date}",
                isFavorite = true,
                useCount = 3,
                createdAt = 1000L,
                updatedAt = 2000L,
            ),
        )

        val streams = TestByteStreams()
        val exportRes = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = BackupExportOptions(includeClips = false, includeVault = false, includeTemplates = true),
        )
        assertTrue(exportRes is BackupResult.Success)

        // Clear templates to test restore
        templateDao.deleteAll()
        assertEquals(0, templateDao.getCount())

        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.REPLACE,
            parts = RestoreParts(includeClips = false, includeVault = false, includeTemplates = true),
        )
        assertTrue(restoreRes is BackupResult.Success)
        val summary = (restoreRes as BackupResult.Success).data
        assertEquals(1, summary.templatesAdded)

        val restored = templateDao.getAllSync()
        assertEquals(1, restored.size)
        assertEquals("Meeting Template", restored[0].title)
        assertEquals("Meeting with {Client} on {Date}", restored[0].body)
        assertTrue(restored[0].isFavorite)
    }
    }

    @Test
    fun exportAndRestore_foldersWithItems_preservesFolderReferences() {
        runTest {
        val folderId = folderDao.insert(
            FolderEntity(
                scope = FolderScope.CLIPS,
                name = "Dev Clips",
                iconKey = "code",
                colorHex = "#1E88E5",
                sortOrder = 0,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )

        clipDao.insert(
            ClipEntity(
                content = "Code snippet in folder",
                contentHash = ContentHasher.sha256Hex(ContentHasher.normalize("Code snippet in folder")),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                isPinned = false,
                isFavorite = false,
                isSensitive = false,
                copyCount = 1,
                folderId = folderId,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )

        val streams = TestByteStreams()
        val exportRes = backupService.exportBackup(
            outputStreamOpener = streams.outputOpener,
            verifyInputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            options = BackupExportOptions(includeClips = true, includeVault = false, includeTemplates = false),
        )
        assertTrue(exportRes is BackupResult.Success)

        // Reset local state
        clipDao.deleteAll()
        folderDao.delete(folderId)
        assertEquals(0, clipDao.allClips.size)
        assertEquals(0, folderDao.getByScopeSync(FolderScope.CLIPS).size)

        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = streams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.REPLACE,
            parts = RestoreParts(includeClips = true, includeVault = false, includeTemplates = false),
        )
        assertTrue(restoreRes is BackupResult.Success)
        val summary = (restoreRes as BackupResult.Success).data
        assertEquals(1, summary.clipsAdded)
        assertEquals(1, summary.foldersAdded)

        val restoredFolders = folderDao.getByScopeSync(FolderScope.CLIPS)
        assertEquals(1, restoredFolders.size)
        assertEquals("Dev Clips", restoredFolders[0].name)

        val restoredClips = clipDao.getAll()
        assertEquals(1, restoredClips.size)
        assertEquals(restoredFolders[0].id, restoredClips[0].folderId)
        }
    }

    @Test
    fun replaceRestore_deletesPreRestoreSnapshotOnSuccess() = runTest(testDispatcher) {
        val initialClip = ClipEntity(
            content = "Existing clip before replace",
            contentHash = ContentHasher.sha256Hex("Existing clip before replace"),
            type = ClipType.TEXT,
            source = ClipSource.MANUAL,
            createdAt = 100L,
            updatedAt = 100L,
        )
        clipDao.insert(initialClip)

        val incomingStreams = TestByteStreams()
        clipDao.deleteAll()
        clipDao.insert(
            ClipEntity(
                content = "Incoming clip",
                contentHash = ContentHasher.sha256Hex("Incoming clip"),
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                createdAt = 200L,
                updatedAt = 200L,
            ),
        )
        assertTrue(
            backupService.exportBackup(
                outputStreamOpener = incomingStreams.outputOpener,
                verifyInputStreamOpener = incomingStreams.inputOpener,
                passphrase = defaultPassphrase,
                options = BackupExportOptions(includeClips = true, includeVault = false, includeTemplates = false),
            ) is BackupResult.Success,
        )

        // Restore local state before running REPLACE restore
        clipDao.deleteAll()
        clipDao.insert(initialClip)

        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = incomingStreams.inputOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.REPLACE,
            parts = RestoreParts(includeClips = true, includeVault = false, includeTemplates = false),
        )
        assertTrue(restoreRes is BackupResult.Success)
        val snapshotFile = File(preRestoreDir, DefaultBackupService.PRE_RESTORE_SNAPSHOT_FILE_NAME)
        assertFalse(snapshotFile.exists())
    }

    @Test
    fun replaceRestore_keepsPreRestoreSnapshotOnFailureAndDataIntact() = runTest(testDispatcher) {
        val existing = ClipEntity(
            content = "Must survive failed replace",
            contentHash = ContentHasher.sha256Hex("Must survive failed replace"),
            type = ClipType.TEXT,
            source = ClipSource.MANUAL,
            createdAt = 100L,
            updatedAt = 100L,
        )
        clipDao.insert(existing)

        val corruptStreamOpener = { java.io.ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }
        val restoreRes = backupService.restoreBackup(
            inputStreamOpener = corruptStreamOpener,
            passphrase = defaultPassphrase,
            mode = RestoreMode.REPLACE,
            parts = RestoreParts(includeClips = true, includeVault = false, includeTemplates = false),
        )
        assertTrue(restoreRes is BackupResult.Failure)

        // Pre-restore encrypted .cvbak snapshot is preserved on disk
        val snapshotFile = File(preRestoreDir, DefaultBackupService.PRE_RESTORE_SNAPSHOT_FILE_NAME)
        assertTrue(snapshotFile.exists())
        assertTrue(snapshotFile.length() > 0L)

        // Original DB clip is still intact
        val remaining = clipDao.getAll()
        assertEquals(1, remaining.size)
        assertEquals("Must survive failed replace", remaining[0].content)
    }
}

