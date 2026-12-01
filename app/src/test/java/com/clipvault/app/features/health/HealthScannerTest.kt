package com.clipvault.app.features.health

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeHealthPreferences
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.features.vault.FakeVaultRepository
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class HealthScannerTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeRepository: FakeVaultRepository
    private lateinit var lockManager: LockManager
    private lateinit var fakeHealthPreferences: FakeHealthPreferences
    private lateinit var healthAnalyzer: HealthAnalyzer
    private lateinit var scanner: DefaultHealthScanner
    private lateinit var testScope: TestScope

    private val commonPasswordsRepo = object : CommonPasswordsRepository {
        override suspend fun getCommonPasswords(): Result<Set<String>> =
            Result.success(setOf("password", "123456"))
    }

    @Before
    fun setUp() {
        val tempDir = tempFolder.newFolder("health_scanner_test")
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

        testScope = TestScope(testDispatcher)
        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = testScope,
            ioDispatcher = testDispatcher,
        )

        fakeRepository = FakeVaultRepository()
        fakeHealthPreferences = FakeHealthPreferences()
        healthAnalyzer = HealthAnalyzer()

        scanner = DefaultHealthScanner(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthAnalyzer = healthAnalyzer,
            commonPasswordsRepository = commonPasswordsRepo,
            healthPreferences = fakeHealthPreferences,
            scope = testScope,
        )
    }

    private fun unlockVault() {
        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))
    }

    @Test
    fun scanVault_whenLocked_emitsLockedAndDoesNotScan() {
        runTest(testDispatcher) {
        scanner.scanVault().test {
            assertEquals(HealthScanResult.Locked, awaitItem())
            awaitComplete()
        }
        assertNull(scanner.latestReport.value)
    }
    }

    @Test
    fun scanVault_whenEmpty_emitsSuccessWithZeroCandidates() {
        runTest(testDispatcher) {
        unlockVault()

        scanner.scanVault().test {
            val result = awaitItem()
            assertTrue(result is HealthScanResult.Success)
            val report = (result as HealthScanResult.Success).report
            assertEquals(0, report.scannedCount)
            assertNull(report.score)
            awaitComplete()
        }
        assertNotNull(scanner.latestReport.value)
    }
    }

    @Test
    fun scanVault_withLoginsAndWifi_emitsProgressAndSuccess() {
        runTest(testDispatcher) {
        unlockVault()

        fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "GitHub",
            payload = LoginPayload(username = "alice", password = "password"),
        )
        fakeRepository.createEntry(
            type = VaultEntryType.WIFI,
            title = "HomeWifi",
            payload = WifiPayload(ssid = "HomeWifi", password = "SecurePassword123!"),
        )

        scanner.scanVault().test {
            val progress0 = awaitItem()
            assertTrue(progress0 is HealthScanResult.Progress)
            assertEquals(0, (progress0 as HealthScanResult.Progress).scanned)

            val progress1 = awaitItem()
            assertTrue(progress1 is HealthScanResult.Progress)
            assertEquals(1, (progress1 as HealthScanResult.Progress).scanned)

            val progress2 = awaitItem()
            assertTrue(progress2 is HealthScanResult.Progress)
            assertEquals(2, (progress2 as HealthScanResult.Progress).scanned)

            val success = awaitItem()
            assertTrue(success is HealthScanResult.Success)
            val report = (success as HealthScanResult.Success).report
            assertEquals(2, report.scannedCount)
            assertTrue(report.issues.any { it.type == IssueType.COMMON })

            awaitComplete()
        }

        assertNotNull(scanner.latestReport.value)
        assertEquals(2, scanner.latestReport.value?.scannedCount)
    }
    }

    @Test
    fun lockManager_whenLocked_clearsLatestReport() {
        runTest(testDispatcher) {
        unlockVault()

        fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "GitHub",
            payload = LoginPayload(username = "alice", password = "password"),
        )

        scanner.scanVault().test {
            awaitItem() // Progress 0
            awaitItem() // Progress 1
            awaitItem() // Success
            awaitComplete()
        }

        assertNotNull(scanner.latestReport.value)

        // Lock vault
        lockManager.lock()
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(scanner.latestReport.value)
    }
    }

    @Test
    fun scanVault_prunesMissingEntriesFromPreferences() {
        runTest(testDispatcher) {
        unlockVault()

        fakeHealthPreferences.ignore(999L, IssueType.WEAK)
        assertEquals(setOf("999:WEAK"), fakeHealthPreferences.ignoredIssues)

        val id = (fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "GitHub",
            payload = LoginPayload(username = "alice", password = "password"),
        ) as com.clipvault.app.features.vault.VaultResult.Success).data

        fakeHealthPreferences.ignore(id, IssueType.WEAK)
        assertEquals(setOf("999:WEAK", "$id:WEAK"), fakeHealthPreferences.ignoredIssues)

        scanner.scanVault().test {
            awaitItem()
            awaitItem()
            awaitItem()
            awaitComplete()
        }

        // 999 should be pruned since it doesn't exist in the vault
        assertEquals(setOf("$id:WEAK"), fakeHealthPreferences.ignoredIssues)
    }
    }
}

