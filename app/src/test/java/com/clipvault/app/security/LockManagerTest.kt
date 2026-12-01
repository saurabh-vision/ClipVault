package com.clipvault.app.security

import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class LockManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var securityPreferences: FakeSecurityPreferences
    private lateinit var fakeKeystore: FakeKeystoreProvider
    private lateinit var cipher: AesGcmCipher
    private lateinit var keyDerivation: KeyDerivation
    private lateinit var attemptLimiter: PassphraseAttemptLimiter
    private lateinit var vaultKeyManager: VaultKeyManager
    private lateinit var storageDir: File
    private lateinit var lockManager: LockManager
    private lateinit var appScope: CoroutineScope

    @Before
    fun setUp() {
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
        storageDir = tempFolder.newFolder("vault_storage")
        timeProvider = FakeTimeProvider(currentTimeMillis = 100_000L, currentElapsedRealtime = 50_000L)
        securityPreferences = FakeSecurityPreferences(
            initialSettings = SecuritySettings(
                autoLockTimeout = AutoLockTimeout.MIN_1,
                lockOnScreenOff = true,
                blockScreenshotsGlobally = false,
            ),
        )
        fakeKeystore = FakeKeystoreProvider()
        cipher = JcaAesGcmCipher()
        keyDerivation = DefaultKeyDerivation()
        attemptLimiter = PassphraseAttemptLimiter(
            storageDir = storageDir,
            timeProvider = timeProvider,
        )
        vaultKeyManager = VaultKeyManager(
            storageDir = storageDir,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = cipher,
            keyDerivation = keyDerivation,
            attemptLimiter = attemptLimiter,
            secureRandom = SecureRandom(),
        )
    }

    private fun createLockManager(): LockManager {
        val manager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = securityPreferences,
            timeProvider = timeProvider,
            scope = appScope,
            ioDispatcher = testDispatcher,
        )
        lockManager = manager
        return manager
    }

    @After
    fun tearDown() {
        if (::lockManager.isInitialized) {
            lockManager.cancel()
        }
        appScope.cancel()
    }

    private fun createFakeSession(): VaultSession {
        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        return VaultSession(dummyKey, cipher, keyDerivation)
    }

    @Test
    fun initialState_whenVaultNotSetUp_isSetupRequired() = testScope.runTest {
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        assertEquals(LockState.SetupRequired, lockManager.state.value)
        assertFalse(lockManager.isUnlocked.value)
    }

    @Test
    fun initialState_whenVaultIsSetUp_isLocked() = testScope.runTest {
        // Create a vault
        vaultKeyManager.createVault("MasterPass123!".toCharArray(), pbkdf2Iterations = 1000)

        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        assertEquals(LockState.Locked, lockManager.state.value)
        assertFalse(lockManager.isUnlocked.value)
    }

    @Test
    fun onUnlocked_setsStateToUnlocked_andLock_revertsToLocked() = testScope.runTest {
        vaultKeyManager.createVault("MasterPass123!".toCharArray(), pbkdf2Iterations = 1000)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)

        assertTrue(lockManager.state.value is LockState.Unlocked)
        assertTrue(lockManager.isUnlocked.value)
        assertFalse(session.isLocked)

        // Lock
        lockManager.lock()

        assertEquals(LockState.Locked, lockManager.state.value)
        assertFalse(lockManager.isUnlocked.value)
        assertTrue(session.isLocked) // Session key zeroed
    }

    @Test
    fun onAppBackgrounded_withImmediateTimeout_locksImmediately() = testScope.runTest {
        securityPreferences.setAutoLockTimeout(AutoLockTimeout.IMMEDIATE)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)
        assertTrue(lockManager.isUnlocked.value)

        lockManager.onAppBackgrounded()
        testScheduler.advanceUntilIdle()

        assertFalse(lockManager.isUnlocked.value)
        assertTrue(session.isLocked)
    }

    @Test
    fun onAppBackgrounded_andForegrounded_afterTimeout_locks() = testScope.runTest {
        securityPreferences.setAutoLockTimeout(AutoLockTimeout.MIN_1)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)

        lockManager.onAppBackgrounded()
        // Advance time by 61 seconds (past 1 min timeout)
        timeProvider.advanceTimeBy(61_000L)

        lockManager.onAppForegrounded()
        testScheduler.advanceUntilIdle()

        assertFalse(lockManager.isUnlocked.value)
        assertTrue(session.isLocked)
    }

    @Test
    fun onAppBackgrounded_andForegrounded_beforeTimeout_remainsUnlocked() = testScope.runTest {
        securityPreferences.setAutoLockTimeout(AutoLockTimeout.MIN_1)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)

        lockManager.onAppBackgrounded()
        // Advance time by only 20 seconds (under 1 min timeout)
        timeProvider.advanceTimeBy(20_000L)

        lockManager.onAppForegrounded()
        testScheduler.advanceUntilIdle()

        assertTrue(lockManager.isUnlocked.value)
        assertFalse(session.isLocked)
    }

    @Test
    fun onScreenOff_whenLockOnScreenOffEnabled_locks() = testScope.runTest {
        securityPreferences.setLockOnScreenOff(true)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)

        lockManager.onScreenOff()
        testScheduler.advanceUntilIdle()

        assertFalse(lockManager.isUnlocked.value)
        assertTrue(session.isLocked)
    }

    @Test
    fun onScreenOff_whenLockOnScreenOffDisabled_remainsUnlocked() = testScope.runTest {
        securityPreferences.setLockOnScreenOff(false)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)

        lockManager.onScreenOff()
        testScheduler.advanceUntilIdle()

        assertTrue(lockManager.isUnlocked.value)
        assertFalse(session.isLocked)
    }

    @Test
    fun idleTimer_locksVaultAfterTimeout_whenVaultScreenVisible() = testScope.runTest {
        securityPreferences.setAutoLockTimeout(AutoLockTimeout.SEC_30)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)
        lockManager.setVaultScreenVisible(true)

        // Advance coroutine delay by 30 seconds
        testScheduler.advanceTimeBy(30_001L)
        testScheduler.runCurrent()

        assertFalse(lockManager.isUnlocked.value)
        assertTrue(session.isLocked)
    }

    @Test
    fun idleTimer_resetsOnUserInteraction() = testScope.runTest {
        securityPreferences.setAutoLockTimeout(AutoLockTimeout.SEC_30)
        val lockManager = createLockManager()
        testScheduler.advanceUntilIdle()

        val session = createFakeSession()
        lockManager.onUnlocked(session)
        lockManager.setVaultScreenVisible(true)

        // 20 seconds pass -> user interacts
        testScheduler.advanceTimeBy(20_000L)
        lockManager.onUserInteraction()

        // Another 20 seconds pass (total 40s since start, but only 20s since interaction)
        testScheduler.advanceTimeBy(20_000L)
        testScheduler.runCurrent()

        assertTrue(lockManager.isUnlocked.value)
        assertFalse(session.isLocked)

        // Another 11 seconds pass (31s since interaction) -> locks
        testScheduler.advanceTimeBy(11_000L)
        testScheduler.runCurrent()

        assertFalse(lockManager.isUnlocked.value)
        assertTrue(session.isLocked)
    }

    @Test
    fun lock_wipesPendingSaveHolderAndScanHandoffHolder() = testScope.runTest {
        val lockManager = createLockManager()
        val identity = com.clipvault.app.features.autofill.RequestIdentity(
            packageName = "com.example.app",
            webDomain = "example.com",
        )
        val token = com.clipvault.app.features.autofill.PendingSaveHolder.store(
            identity = identity,
            username = "alice",
            password = "secretPassword",
        )
        assertTrue(com.clipvault.app.features.autofill.PendingSaveHolder.peek(token) != null)

        lockManager.lock()

        assertTrue(com.clipvault.app.features.autofill.PendingSaveHolder.peek(token) == null)
        assertFalse(com.clipvault.app.features.scan.ScanHandoffHolder.hasPendingEntry())
    }
}

