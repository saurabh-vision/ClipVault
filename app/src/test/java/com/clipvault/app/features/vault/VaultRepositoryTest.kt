package com.clipvault.app.features.vault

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
import com.clipvault.app.data.local.FakeTransactionRunner
import com.clipvault.app.data.local.dao.FakeVaultDao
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
@Suppress("LargeClass")
class VaultRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeVaultDao: FakeVaultDao
    private lateinit var transactionRunner: FakeTransactionRunner
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var lockManager: LockManager
    private lateinit var vaultKeyManager: VaultKeyManager
    private lateinit var repository: DefaultVaultRepository
    private lateinit var appScope: CoroutineScope
    private lateinit var cipher: JcaAesGcmCipher
    private lateinit var keyDerivation: DefaultKeyDerivation

    private val testVmkBytes = ByteArray(32) { (it + 1).toByte() }

    @Before
    fun setUp() {
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
        fakeVaultDao = FakeVaultDao()
        transactionRunner = FakeTransactionRunner(fakeVaultDao)
        timeProvider = FakeTimeProvider()

        val storageDir: File = tempFolder.newFolder("vault_repo_test")
        cipher = JcaAesGcmCipher()
        keyDerivation = DefaultKeyDerivation(testDispatcher)
        val attemptLimiter = PassphraseAttemptLimiter(storageDir, timeProvider)

        vaultKeyManager = VaultKeyManager(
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

        repository = DefaultVaultRepository(
            vaultDao = fakeVaultDao,
            lockManager = lockManager,
            transactionRunner = transactionRunner,
            timeProvider = timeProvider,
            ioDispatcher = testDispatcher,
        )
    }

    @After
    fun tearDown() {
        lockManager.cancel()
        appScope.cancel()
    }

    private fun unlockVault(): VaultSession {
        val vmkCopy = testVmkBytes.copyOf()
        val secretVmk = SecretBytes.wrapAndWipeSource(vmkCopy)
        val session = VaultSession(secretVmk, cipher, keyDerivation)
        lockManager.onUnlocked(session)
        return session
    }

    @Test
    fun roundTrip_allEntryTypes_createAndGet() {
        runTest {
        unlockVault()

        // 1. LOGIN
        val login = LoginPayload(username = "alice@corp.com", password = "secretPassword123!")
        val loginIdRes = repository.createEntry(VaultEntryType.LOGIN, "Work Login", login)
        assertTrue(loginIdRes is VaultResult.Success)
        val loginId = (loginIdRes as VaultResult.Success).data
        val getLoginRes = repository.getEntry(loginId)
        assertTrue(getLoginRes is VaultResult.Success)
        val loginEntry = (getLoginRes as VaultResult.Success).data
        assertEquals("Work Login", loginEntry.title)
        assertEquals(login, loginEntry.payload)

        // 2. SECURE_NOTE
        val note = SecureNotePayload("Confidential recovery notes.")
        val noteIdRes = repository.createEntry(VaultEntryType.SECURE_NOTE, "Secret Note", note)
        val noteId = (noteIdRes as VaultResult.Success).data
        val getNoteRes = repository.getEntry(noteId)
        assertEquals(note, (getNoteRes as VaultResult.Success).data.payload)

        // 3. CARD
        val card = CardPayload(number = "4111222233334444", expiryMonth = 10, expiryYear = 2028)
        val cardIdRes = repository.createEntry(VaultEntryType.CARD, "Debit Card", card)
        val cardId = (cardIdRes as VaultResult.Success).data
        val getCardRes = repository.getEntry(cardId)
        assertEquals(card, (getCardRes as VaultResult.Success).data.payload)

        // 4. WIFI
        val wifi = WifiPayload(ssid = "OfficeWifi", password = "SecretWifiPass", security = WifiSecurity.WPA3)
        val wifiIdRes = repository.createEntry(VaultEntryType.WIFI, "Office", wifi)
        val wifiId = (wifiIdRes as VaultResult.Success).data
        val getWifiRes = repository.getEntry(wifiId)
        assertEquals(wifi, (getWifiRes as VaultResult.Success).data.payload)

        // 5. IDENTITY
        val idPayload = IdentityPayload(label = "Passport", idNumber = "P123456789")
        val idRes = repository.createEntry(VaultEntryType.IDENTITY, "My Passport", idPayload)
        val entryId = (idRes as VaultResult.Success).data
        val getIdRes = repository.getEntry(entryId)
        assertEquals(idPayload, (getIdRes as VaultResult.Success).data.payload)
    }
    }

    @Test
    fun subtitleMasking_generatedCorrectlyInSummaries() {
        runTest {
        unlockVault()

        val login = LoginPayload(username = "bob@example.com", password = "secretPassword123!")
        val loginId = (repository.createEntry(VaultEntryType.LOGIN, "Bob Login", login) as VaultResult.Success).data

        val card = CardPayload(number = "4111222233334444")
        val cardId = (repository.createEntry(VaultEntryType.CARD, "Credit Card", card) as VaultResult.Success).data

        val wifi = WifiPayload(ssid = "CoffeeShop-Guest")
        val wifiId = (repository.createEntry(VaultEntryType.WIFI, "Cafe Wifi", wifi) as VaultResult.Success).data

        val summaries = (repository.observeSummaries().first() as VaultResult.Success).data
        val summaryMap = summaries.associateBy { it.id }

        assertEquals("b***@example.com", summaryMap[loginId]?.subtitle)
        assertEquals("•••• 4444", summaryMap[cardId]?.subtitle)
        assertEquals("CoffeeShop-Guest", summaryMap[wifiId]?.subtitle)
    }
    }

    @Test
    fun aadBinding_swappingBlobsBetweenRows_failsDecryption() {
        runTest {
        unlockVault()

        val note1 = SecureNotePayload("Note 1 secret")
        val id1 = (repository.createEntry(VaultEntryType.SECURE_NOTE, "Title 1", note1) as VaultResult.Success).data

        val note2 = SecureNotePayload("Note 2 secret")
        val id2 = (repository.createEntry(VaultEntryType.SECURE_NOTE, "Title 2", note2) as VaultResult.Success).data

        val row2 = fakeVaultDao.getById(id2)!!

        // Swap blobs: put row2's blob into row1
        fakeVaultDao.updateBlob(id1, row2.payloadBlob, row2.payloadVersion, timeProvider.nowMillis())

        val getRes = repository.getEntry(id1)
        assertTrue(getRes is VaultResult.Failure)
        assertEquals(VaultError.Corrupted, (getRes as VaultResult.Failure).error)
    }
    }

    @Test
    fun tamperDetection_alteredCiphertext_failsDecryption() {
        runTest {
        unlockVault()

        val note = SecureNotePayload("Confidential text")
        val id = (repository.createEntry(VaultEntryType.SECURE_NOTE, "Note", note) as VaultResult.Success).data

        val row = fakeVaultDao.getById(id)!!
        val tamperedBlob = row.payloadBlob.copyOf()
        tamperedBlob[tamperedBlob.size - 1] = (tamperedBlob[tamperedBlob.size - 1].toInt() xor 0xFF).toByte()

        fakeVaultDao.updateBlob(id, tamperedBlob, row.payloadVersion, timeProvider.nowMillis())

        val getRes = repository.getEntry(id)
        assertTrue(getRes is VaultResult.Failure)
        assertEquals(VaultError.Corrupted, (getRes as VaultResult.Failure).error)
    }
    }

    @Test
    fun lockedSession_allOperationsReturnLocked() {
        runTest {
        // Vault is initially locked
        val payload = SecureNotePayload("Secret")

        assertEquals(VaultResult.Locked, repository.createEntry(VaultEntryType.SECURE_NOTE, "Title", payload))
        assertEquals(VaultResult.Locked, repository.getEntry(1L))
        assertEquals(
            VaultResult.Locked,
            repository.updateEntry(
                VaultEntry(
                    id = 1L,
                    type = VaultEntryType.SECURE_NOTE,
                    title = "Title",
                    payload = payload,
                    createdAt = 0L,
                    updatedAt = 0L,
                ),
            ),
        )
        assertEquals(VaultResult.Locked, repository.setFavorite(1L, true))
        assertEquals(VaultResult.Locked, repository.moveToTrash(listOf(1L)))
        assertEquals(VaultResult.Locked, repository.restore(listOf(1L)))
        assertEquals(VaultResult.Locked, repository.deletePermanently(listOf(1L)))
        assertEquals(VaultResult.Locked, repository.emptyTrash())
        assertEquals(VaultResult.Locked, repository.search("query"))
        assertEquals(VaultResult.Locked, repository.observeSummaries().first())
        assertEquals(VaultResult.Locked, repository.observeTrash().first())
        assertEquals(VaultResult.Locked, repository.observeCounts().first())
    }
    }

    @Test
    fun flows_reactToLock_emitLockedWhenLocked() {
        runTest {
        unlockVault()

        val note = SecureNotePayload("Secret")
        repository.createEntry(VaultEntryType.SECURE_NOTE, "Note Title", note)

        val flow = repository.observeSummaries()
        val unlockedRes = flow.first()
        assertTrue(unlockedRes is VaultResult.Success)
        assertEquals(1, (unlockedRes as VaultResult.Success).data.size)

        // Lock vault
        lockManager.lock()

        val lockedRes = flow.first()
        assertEquals(VaultResult.Locked, lockedRes)
    }
    }

    @Test
    fun encryptFailure_rollsBackTransaction_leavesNoRow() {
        runTest {
        val vmkCopy = testVmkBytes.copyOf()
        val secretVmk = SecretBytes.wrapAndWipeSource(vmkCopy)
        val failingCipher = object : com.clipvault.app.security.AesGcmCipher {
            override fun encrypt(
                key: SecretBytes,
                plaintext: ByteArray,
                aad: ByteArray?,
            ): com.clipvault.app.security.CryptoResult<com.clipvault.app.security.CryptoEnvelope> {
                return com.clipvault.app.security.CryptoResult.Failure(
                    com.clipvault.app.security.CryptoError.UNKNOWN,
                    "Simulated encryption failure",
                )
            }

            override fun decrypt(
                key: SecretBytes,
                envelope: com.clipvault.app.security.CryptoEnvelope,
                aad: ByteArray?,
            ): com.clipvault.app.security.CryptoResult<ByteArray> {
                return com.clipvault.app.security.CryptoResult.Failure(
                    com.clipvault.app.security.CryptoError.UNKNOWN,
                    "Simulated decryption failure",
                )
            }
        }
        val failingSession = VaultSession(secretVmk, failingCipher, keyDerivation)
        lockManager.onUnlocked(failingSession)

        val note = SecureNotePayload("Secret")
        val result = repository.createEntry(VaultEntryType.SECURE_NOTE, "Aborted", note)

        assertTrue(result is VaultResult.Failure)
        assertTrue(fakeVaultDao.getAllForReencryption().isEmpty())
    }
    }

    @Test
    fun validation_rulesEnforced() {
        runTest {
        unlockVault()

        val note = SecureNotePayload("Note")
        // Blank title
        val blankRes = repository.createEntry(VaultEntryType.SECURE_NOTE, "   ", note)
        assertTrue(blankRes is VaultResult.Failure)
        assertTrue((blankRes as VaultResult.Failure).error is VaultError.ValidationFailed)

        // Long title
        val longRes = repository.createEntry(VaultEntryType.SECURE_NOTE, "a".repeat(201), note)
        assertTrue(longRes is VaultResult.Failure)

        // Invalid wifi SSID
        val badWifi = WifiPayload(ssid = "a".repeat(33))
        val wifiRes = repository.createEntry(VaultEntryType.WIFI, "Wifi", badWifi)
        assertTrue(wifiRes is VaultResult.Failure)

        // Card with invalid Luhn should still save successfully (warning only)
        val badLuhnCard = CardPayload(number = "49927398717")
        assertFalse(VaultValidation.checkLuhn(badLuhnCard.number))
        val cardRes = repository.createEntry(VaultEntryType.CARD, "Bad Luhn Card", badLuhnCard)
        assertTrue(cardRes is VaultResult.Success)
    }
    }

    @Test
    fun corruptedEntry_doesNotBreakListing() {
        runTest {
        unlockVault()

        val note1 = SecureNotePayload("Valid note")
        val res1 = repository.createEntry(VaultEntryType.SECURE_NOTE, "Valid Note", note1)
        val id1 = (res1 as VaultResult.Success).data

        val note2 = SecureNotePayload("Corrupted note")
        val res2 = repository.createEntry(VaultEntryType.SECURE_NOTE, "Corrupted Note", note2)
        val id2 = (res2 as VaultResult.Success).data

        // Corrupt row 2's payload blob
        fakeVaultDao.updateBlob(id2, byteArrayOf(1, 2, 3), 1, timeProvider.nowMillis())

        val summaries = (repository.observeSummaries().first() as VaultResult.Success).data
        assertEquals(2, summaries.size)

        // Fetching corrupted entry returns Failure(Corrupted)
        val getRes = repository.getEntry(id2)
        assertTrue(getRes is VaultResult.Failure)
        assertEquals(VaultError.Corrupted, (getRes as VaultResult.Failure).error)
    }
    }

    @Test
    fun trash_restore_permanentDelete_andMaintenance() {
        runTest {
        unlockVault()

        val note = SecureNotePayload("Content")
        val id = (repository.createEntry(VaultEntryType.SECURE_NOTE, "Note", note) as VaultResult.Success).data

        // Move to trash
        repository.moveToTrash(listOf(id))
        assertTrue((repository.observeSummaries().first() as VaultResult.Success).data.isEmpty())
        assertEquals(1, (repository.observeTrash().first() as VaultResult.Success).data.size)

        // Restore
        repository.restore(listOf(id))
        assertEquals(1, (repository.observeSummaries().first() as VaultResult.Success).data.size)
        assertTrue((repository.observeTrash().first() as VaultResult.Success).data.isEmpty())

        // Move to trash again and maintenance
        repository.moveToTrash(listOf(id))
        // Advance time by 31 days
        timeProvider.advanceTimeBy(31 * 24 * 60 * 60 * 1000L)
        val maintenanceRes = repository.runMaintenance(trashRetentionDays = 30)
        assertTrue(maintenanceRes is VaultResult.Success)
        assertEquals(1, (maintenanceRes as VaultResult.Success).data)

        // Entry is permanently deleted
        assertNull(fakeVaultDao.getById(id))
    }
    }

    @Test
    fun titleSearch_escapingWildcards() {
        runTest {
        unlockVault()

        val note1 = SecureNotePayload("100% discount")
        repository.createEntry(VaultEntryType.SECURE_NOTE, "Promo 100% Sale", note1)

        val note2 = SecureNotePayload("Under score")
        repository.createEntry(VaultEntryType.SECURE_NOTE, "test_prefix", note2)

        val note3 = SecureNotePayload("Plain text")
        repository.createEntry(VaultEntryType.SECURE_NOTE, "Normal Note", note3)

        // Search with literal "%"
        val search1 = (repository.search("100%") as VaultResult.Success).data
        assertEquals(1, search1.size)
        assertEquals("Promo 100% Sale", search1[0].title)

        // Search with literal "_"
        val search2 = (repository.search("test_") as VaultResult.Success).data
        assertEquals(1, search2.size)
        assertEquals("test_prefix", search2[0].title)
    }
    }

    @Test
    fun getEntry_markUsed_updatesLastUsedAt() {
        runTest {
        unlockVault()

        val note = SecureNotePayload("Note")
        val id = (repository.createEntry(VaultEntryType.SECURE_NOTE, "Note", note) as VaultResult.Success).data
        assertNull(fakeVaultDao.getById(id)?.lastUsedAt)

        timeProvider.setTime(2_000_000L)
        val getRes = repository.getEntry(id, markUsed = true)
        assertTrue(getRes is VaultResult.Success)
        assertEquals(2_000_000L, (getRes as VaultResult.Success).data.lastUsedAt)
        assertEquals(2_000_000L, fakeVaultDao.getById(id)?.lastUsedAt)
    }
    }
}

