package com.clipvault.app.features.folders

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.FakeTransactionRunner
import com.clipvault.app.data.local.dao.FakeFolderDao
import com.clipvault.app.data.local.dao.FakeTemplateDao
import com.clipvault.app.data.local.dao.FakeVaultDao
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.rules.ClipRule
import com.clipvault.app.features.rules.RuleAction
import com.clipvault.app.features.rules.RuleCondition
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
class FolderRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var appScope: CoroutineScope
    private lateinit var fakeFolderDao: FakeFolderDao
    private lateinit var fakeClipDao: FakeClipDao
    private lateinit var fakeTemplateDao: FakeTemplateDao
    private lateinit var fakeVaultDao: FakeVaultDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var lockManager: LockManager
    private lateinit var repository: DefaultFolderRepository

    @Before
    fun setUp() {
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
        fakeFolderDao = FakeFolderDao()
        fakeClipDao = FakeClipDao()
        fakeTemplateDao = FakeTemplateDao()
        fakeVaultDao = FakeVaultDao()

        fakeFolderDao.clipDao = fakeClipDao
        fakeFolderDao.templateDao = fakeTemplateDao
        fakeFolderDao.vaultDao = fakeVaultDao

        timeProvider = FakeTimeProvider()

        val storageDir: File = tempFolder.newFolder("folder_repo_test")
        val cipher = JcaAesGcmCipher()
        val keyDerivation = DefaultKeyDerivation(testDispatcher)
        val attemptLimiter = PassphraseAttemptLimiter(storageDir, timeProvider)

        val vaultKeyManager = VaultKeyManager(
            storageDir = storageDir,
            keystoreProvider = FakeKeystoreProvider(),
            aesGcmCipher = cipher,
            keyDerivation = keyDerivation,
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

        repository = DefaultFolderRepository(
            folderDao = fakeFolderDao,
            clipDao = fakeClipDao,
            templateDao = fakeTemplateDao,
            vaultDao = fakeVaultDao,
            transactionRunner = FakeTransactionRunner(),
            timeProvider = timeProvider,
            lockManager = lockManager,
        )
    }

    @After
    fun tearDown() {
        lockManager.cancel()
        appScope.cancel()
    }

    private fun unlockVault(): VaultSession {
        val testVmkBytes = ByteArray(32) { 0x42 }
        val secretVmk = SecretBytes.wrapAndWipeSource(testVmkBytes)
        val session = VaultSession(secretVmk, JcaAesGcmCipher(), DefaultKeyDerivation(testDispatcher))
        lockManager.onUnlocked(session)
        return session
    }

    @Test
    fun createFolder_validInputs_persistsAndReturnsDomainFolder() {
        runTest {
        val result = repository.createFolder(
            scope = FolderScope.CLIPS,
            name = "Work",
            iconKey = "work",
            colorHex = "#1E88E5",
        )
        assertTrue(result.isSuccess)
        val folder = result.getOrThrow()
        assertTrue(folder.id > 0)
        assertEquals("Work", folder.name)
        assertEquals("work", folder.iconKey)
        assertEquals("#1E88E5", folder.colorHex)
        assertEquals(0, folder.displayOrder)

        val retrieved = repository.getFolderSync(folder.id)
        assertNotNull(retrieved)
        assertEquals(folder.id, retrieved?.id)
    }
    }

    @Test
    fun createFolder_duplicateNameInSameScope_fails() {
        runTest {
        val first = repository.createFolder(FolderScope.CLIPS, "Work", "work", "#1E88E5")
        assertTrue(first.isSuccess)

        val duplicate = repository.createFolder(FolderScope.CLIPS, "work", "folder", "#E53935")
        assertTrue(duplicate.isFailure)
        assertTrue(duplicate.exceptionOrNull() is FolderValidationException)

        // Same name in different scope is allowed
        val otherScope = repository.createFolder(FolderScope.TEMPLATES, "Work", "work", "#1E88E5")
        assertTrue(otherScope.isSuccess)
    }
    }

    @Test
    fun createFolder_scopeLimitReached_failsWhen50FoldersExist() {
        runTest {
        for (i in 1..50) {
            val res = repository.createFolder(FolderScope.CLIPS, "Folder $i", "folder", "#1E88E5")
            assertTrue("Folder $i creation must succeed", res.isSuccess)
        }
        val overflow = repository.createFolder(FolderScope.CLIPS, "Folder 51", "folder", "#1E88E5")
        assertTrue(overflow.isFailure)
        val exception = overflow.exceptionOrNull() as? FolderValidationException
        assertNotNull(exception)
        assertTrue(exception!!.errors.any { it is FolderValidationError.MaxFoldersReached })
    }
    }

    @Test
    fun updateFolder_modifiesNameIconAndColor() {
        runTest {
        val created = repository.createFolder(FolderScope.CLIPS, "Old Name", "folder", "#1E88E5").getOrThrow()
        val updated = repository.updateFolder(created.id, "New Name", "star", "#FB8C00").getOrThrow()

        assertEquals("New Name", updated.name)
        assertEquals("star", updated.iconKey)
        assertEquals("#FB8C00", updated.colorHex)

        val fetched = repository.getFolderSync(created.id)
        assertEquals("New Name", fetched?.name)
        assertEquals("star", fetched?.iconKey)
    }
    }

    @Test
    fun reorderFolders_updatesDisplayOrdersCorrectly() {
        runTest {
        val f1 = repository.createFolder(FolderScope.CLIPS, "Folder A", "folder", "#1E88E5").getOrThrow()
        val f2 = repository.createFolder(FolderScope.CLIPS, "Folder B", "folder", "#1E88E5").getOrThrow()
        val f3 = repository.createFolder(FolderScope.CLIPS, "Folder C", "folder", "#1E88E5").getOrThrow()

        repository.reorderFolders(FolderScope.CLIPS, listOf(f3.id, f1.id, f2.id))

        val ordered = repository.observeFolders(FolderScope.CLIPS).first()
        assertEquals(3, ordered.size)
        assertEquals(f3.id, ordered[0].id)
        assertEquals(f1.id, ordered[1].id)
        assertEquals(f2.id, ordered[2].id)
    }
    }

    @Test
    fun deleteFolder_nonDestructive_clearsItemReferencesAndRemovesFolder() {
        runTest {
        val folder = repository.createFolder(FolderScope.CLIPS, "Temporary", "folder", "#1E88E5").getOrThrow()

        // Place a clip inside the folder
        val clipId = fakeClipDao.insert(
            ClipEntity(
                id = 0,
                content = "Test content",
                contentHash = "hash123",
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                folderId = folder.id,
                createdAt = timeProvider.nowMillis(),
                updatedAt = timeProvider.nowMillis(),
            ),
        )

        val deleteResult = repository.deleteFolder(folder.id)
        assertTrue(deleteResult.isSuccess)
        val summary = deleteResult.getOrThrow()
        assertEquals(1, summary.itemCount)

        // Verify folder is gone
        assertNull(repository.getFolderSync(folder.id))

        // Verify clip still exists and has folderId == null
        val clip = fakeClipDao.getById(clipId)
        assertNotNull(clip)
        assertNull(clip?.folderId)
    }
    }

    @Test
    fun moveItems_updatesTargetFolderId() {
        runTest {
        val targetFolder = repository.createFolder(FolderScope.CLIPS, "Target", "folder", "#1E88E5").getOrThrow()
        val clipId = fakeClipDao.insert(
            ClipEntity(
                id = 0,
                content = "Unfiled clip",
                contentHash = "hash456",
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                folderId = null,
                createdAt = timeProvider.nowMillis(),
                updatedAt = timeProvider.nowMillis(),
            ),
        )

        repository.moveItems(FolderScope.CLIPS, listOf(clipId), targetFolder.id)
        assertEquals(targetFolder.id, fakeClipDao.getById(clipId)?.folderId)

        repository.moveItems(FolderScope.CLIPS, listOf(clipId), null)
        assertNull(fakeClipDao.getById(clipId)?.folderId)
    }
    }

    @Test
    fun addSuggestedFolders_whenEmpty_insertsDefaults() {
        runTest {
        val result = repository.addSuggestedFolders(FolderScope.CLIPS)
        assertTrue(result.isSuccess)
        assertEquals(4, result.getOrThrow())

        val folders = repository.observeFolders(FolderScope.CLIPS).first()
        assertEquals(4, folders.size)
        assertTrue(folders.any { it.name == "Work" })
        assertTrue(folders.any { it.name == "Personal" })
        assertTrue(folders.any { it.name == "Code" })
        assertTrue(folders.any { it.name == "Finance" })
    }
    }

    @Test
    fun repairFolderIntegrity_cleansUpOrphanedReferences() {
        runTest {
        val orphanClipId = fakeClipDao.insert(
            ClipEntity(
                id = 0,
                content = "Orphan clip",
                contentHash = "orphan_hash",
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                folderId = 9999L, // non-existent folder
                createdAt = timeProvider.nowMillis(),
                updatedAt = timeProvider.nowMillis(),
            ),
        )

        val repairResult = repository.repairFolderIntegrity()
        assertEquals(1, repairResult.clipsRepaired)
        assertNull(fakeClipDao.getById(orphanClipId)?.folderId)
    }
    }

    @Test
    fun vaultFolders_hiddenWhenVaultIsLocked_visibleWhenUnlocked() {
        runTest {
        // Vault is locked initially
        val foldersBeforeUnlock = repository.observeFolders(FolderScope.VAULT).first()
        assertTrue("Vault folders must be empty when locked", foldersBeforeUnlock.isEmpty())

        // Unlock vault and create a folder
        unlockVault()
        repository.createFolder(FolderScope.VAULT, "Logins", "key", "#1E88E5")

        val foldersUnlocked = repository.observeFolders(FolderScope.VAULT).first()
        assertEquals(1, foldersUnlocked.size)
        assertEquals("Logins", foldersUnlocked[0].name)

        // Lock vault again
        lockManager.lock()
        val foldersRelocked = repository.observeFolders(FolderScope.VAULT).first()
        assertTrue("Vault folders must be empty after lock", foldersRelocked.isEmpty())
    }
    }

    @Test
    fun deleteFolder_reportsAffectedRulesCountWithoutDeletingRules() {
        runTest {
        val fakeCapturePrefs = FakeCapturePreferences()
        val repoWithPrefs = DefaultFolderRepository(
            folderDao = fakeFolderDao,
            clipDao = fakeClipDao,
            templateDao = fakeTemplateDao,
            vaultDao = fakeVaultDao,
            transactionRunner = FakeTransactionRunner(),
            timeProvider = timeProvider,
            lockManager = lockManager,
            capturePreferences = fakeCapturePrefs,
        )
        val finance = repoWithPrefs.createFolder(FolderScope.CLIPS, "Finance", "wallet", "#43A047").getOrThrow()
        val rule = ClipRule(
            id = "finance-rule",
            name = "Move UPI",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.UPI))),
            actions = listOf(RuleAction.MoveToFolder(finance.id)),
        )
        fakeCapturePrefs.setRules(listOf(rule))

        val summary = repoWithPrefs.deleteFolder(finance.id).getOrThrow()
        assertEquals(1, summary.affectedRulesCount)
        assertEquals(listOf(rule), fakeCapturePrefs.rulesStateFlow.first().rules)
    }
    }
}

