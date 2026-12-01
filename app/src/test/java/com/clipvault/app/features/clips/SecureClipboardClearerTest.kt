package com.clipvault.app.features.clips

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.PendingClearRecord
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.VaultKeyManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class SecureClipboardClearerTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testScope = TestScope(testDispatcher)
    private lateinit var clipboardHelper: FakeClipboardHelper
    private lateinit var securityPreferences: FakeSecurityPreferences
    private lateinit var lockManager: LockManager
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var clearer: DefaultSecureClipboardClearer

    private fun hash(text: String): String {
        return ContentHasher.sha256Hex(ContentHasher.normalize(text))
    }

    @Before
    fun setUp() {
        val tempDir = tempFolder.newFolder("clearer_test")
        clipboardHelper = FakeClipboardHelper()
        securityPreferences = FakeSecurityPreferences()
        timeProvider = FakeTimeProvider(1_000_000L)

        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = FakeKeystoreProvider(),
            aesGcmCipher = JcaAesGcmCipher(),
            keyDerivation = DefaultKeyDerivation(),
            attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider),
            secureRandom = SecureRandom(),
        )

        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = securityPreferences,
            timeProvider = timeProvider,
            scope = testScope,
            ioDispatcher = testDispatcher,
        )

        clearer = DefaultSecureClipboardClearer(
            clipboardHelper = clipboardHelper,
            securityPreferences = securityPreferences,
            lockManager = lockManager,
            timeProvider = timeProvider,
            scope = testScope,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun `scheduleClear clears clipboard after delay when hash matches`() {
        runTest(testDispatcher) {
        val secret = "super_secret_password"
        clipboardHelper.copy(secret, isSensitive = true)
        val secretHash = hash(secret)

        clearer.scheduleClear(secretHash, ClearDelay.SEC_15)
        assertEquals(secret, clipboardHelper.readPrimaryClipText())

        // Advance before deadline
        timeProvider.advanceTimeBy(14_000L)
        testScope.advanceTimeBy(14_000L)
        assertEquals(secret, clipboardHelper.readPrimaryClipText())

        // Advance past deadline
        timeProvider.advanceTimeBy(2_000L)
        testScope.advanceTimeBy(2_000L)
        testScope.advanceUntilIdle()

        assertTrue(clipboardHelper.readPrimaryClipText().isNullOrEmpty())
    }
    }

    @Test
    fun `scheduleClear skips clear if user copied something else in between`() {
        runTest(testDispatcher) {
        val secret = "password123"
        clipboardHelper.copy(secret, isSensitive = true)
        val secretHash = hash(secret)

        clearer.scheduleClear(secretHash, ClearDelay.SEC_15)

        // User copies something else externally
        val newerContent = "https://example.com"
        clipboardHelper.copy(newerContent, isSensitive = false)

        timeProvider.advanceTimeBy(16_000L)
        testScope.advanceTimeBy(16_000L)
        testScope.advanceUntilIdle()

        // Clipboard must NOT be wiped
        assertEquals(newerContent, clipboardHelper.readPrimaryClipText())
    }
    }

    @Test
    fun `scheduleClear with OFF delay does nothing`() {
        runTest(testDispatcher) {
        val secret = "password123"
        clipboardHelper.copy(secret, isSensitive = true)
        val secretHash = hash(secret)

        clearer.scheduleClear(secretHash, ClearDelay.OFF)

        timeProvider.advanceTimeBy(60_000L)
        testScope.advanceTimeBy(60_000L)
        testScope.advanceUntilIdle()

        assertEquals(secret, clipboardHelper.readPrimaryClipText())
    }
    }

    @Test
    fun `rescheduling cancels previous timer and resets deadline`() {
        runTest(testDispatcher) {
        val secret1 = "secret1"
        clipboardHelper.copy(secret1, isSensitive = true)
        clearer.scheduleClear(hash(secret1), ClearDelay.SEC_15)

        timeProvider.advanceTimeBy(10_000L)
        testScope.advanceTimeBy(10_000L)

        val secret2 = "secret2"
        clipboardHelper.copy(secret2, isSensitive = true)
        clearer.scheduleClear(hash(secret2), ClearDelay.SEC_30)

        // At 16s from start (6s after second schedule), secret1 would have cleared, but shouldn't now
        timeProvider.advanceTimeBy(6_000L)
        testScope.advanceTimeBy(6_000L)
        assertEquals(secret2, clipboardHelper.readPrimaryClipText())

        // Advance remaining 25s
        timeProvider.advanceTimeBy(25_000L)
        testScope.advanceTimeBy(25_000L)
        testScope.advanceUntilIdle()
        assertTrue(clipboardHelper.readPrimaryClipText().isNullOrEmpty())
    }
    }

    @Test
    fun `onVaultLocked immediately clears clipboard when clearOnLock is true`() {
        runTest(testDispatcher) {
        val secret = "vault_secret"
        clipboardHelper.copy(secret, isSensitive = true)
        val secretHash = hash(secret)

        clearer.scheduleClear(secretHash, ClearDelay.MIN_2)
        assertEquals(secret, clipboardHelper.readPrimaryClipText())

        // Vault locks immediately
        lockManager.lock()
        testScope.advanceUntilIdle()

        assertTrue(clipboardHelper.readPrimaryClipText().isNullOrEmpty())
    }
    }

    @Test
    fun `checkCatchUp clears clipboard if deadline expired during process death`() {
        runTest(testDispatcher) {
        val secret = "persisted_secret"
        clipboardHelper.copy(secret, isSensitive = true)
        val secretHash = hash(secret)

        // Simulate pending clear persisted before process killed
        securityPreferences.setPendingClear(
            PendingClearRecord(
                deadlineEpochMs = timeProvider.nowMillis() - 5_000L, // Expired 5 seconds ago
                writtenTextHash = secretHash,
            )
        )

        clearer.checkCatchUp()
        testScope.advanceUntilIdle()

        assertTrue(clipboardHelper.readPrimaryClipText().isNullOrEmpty())
        assertNull(securityPreferences.pendingClearFlow.first())
    }
    }

    @Test
    fun `unreadable clipboard falls back to isLastWrittenHash verification`() {
        runTest(testDispatcher) {
        val secret = "secret_background"
        clipboardHelper.copy(secret, isSensitive = true)
        val secretHash = hash(secret)

        clearer.scheduleClear(secretHash, ClearDelay.SEC_15)

        // Make clipboard unreadable (simulating Android 10+ background read restriction)
        clipboardHelper.simulateBackgroundRestriction = true

        timeProvider.advanceTimeBy(16_000L)
        testScope.advanceTimeBy(16_000L)
        testScope.advanceUntilIdle()

        // Since isLastWrittenHash is true, it proceeds to clear
        assertTrue(clipboardHelper.clearCallCount > 0)
    }
    }
}
