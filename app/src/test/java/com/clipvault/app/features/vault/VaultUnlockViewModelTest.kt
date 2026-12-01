package com.clipvault.app.features.vault

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.security.BiometricAvailability
import com.clipvault.app.security.BiometricResult
import com.clipvault.app.security.FakeBiometricAuthenticator
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeSecurityPreferences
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class VaultUnlockViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var storageDir: File
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var fakeKeystore: FakeKeystoreProvider
    private lateinit var fakeBiometric: FakeBiometricAuthenticator
    private lateinit var securityPreferences: FakeSecurityPreferences
    private lateinit var vaultKeyManager: VaultKeyManager
    private lateinit var lockManager: LockManager
    private lateinit var attemptLimiter: PassphraseAttemptLimiter
    private lateinit var appScope: CoroutineScope

    private val validPassphrase = "MasterSecurePass#123"

    @Before
    fun setUp() {
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
        storageDir = tempFolder.newFolder("vault_unlock_test")
        timeProvider = FakeTimeProvider()
        fakeKeystore = FakeKeystoreProvider()
        fakeBiometric = FakeBiometricAuthenticator(availability = BiometricAvailability.AVAILABLE)
        securityPreferences = FakeSecurityPreferences()

        val cipher = JcaAesGcmCipher()
        val keyDerivation = DefaultKeyDerivation(testDispatcher)
        attemptLimiter = PassphraseAttemptLimiter(storageDir, timeProvider)

        vaultKeyManager = VaultKeyManager(
            storageDir = storageDir,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = cipher,
            keyDerivation = keyDerivation,
            attemptLimiter = attemptLimiter,
            secureRandom = SecureRandom(),
        )

        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = securityPreferences,
            timeProvider = timeProvider,
            scope = appScope,
            ioDispatcher = testDispatcher,
        )
    }

    private suspend fun precreateVault() {
        vaultKeyManager.createVault(validPassphrase.toCharArray(), pbkdf2Iterations = 1000)
    }

    @After
    fun tearDown() {
        lockManager.cancel()
        appScope.cancel()
    }

    private fun createViewModel(): VaultUnlockViewModel {
        return VaultUnlockViewModel(
            vaultKeyManager = vaultKeyManager,
            biometricAuthenticator = fakeBiometric,
            lockManager = lockManager,
            attemptLimiter = attemptLimiter,
            defaultDispatcher = testDispatcher,
        )
    }

    @Test
    fun unlockWithPassphrase_withCorrectPassphrase_unlocks() {
        runTest {
        precreateVault()
        val viewModel = createViewModel()
        assertFalse(lockManager.isUnlocked.value)

        viewModel.onPassphraseChanged(validPassphrase)
        viewModel.unlockWithPassphrase()
        testScheduler.advanceUntilIdle()

        assertTrue(lockManager.state.value is LockState.Unlocked)
        assertTrue(lockManager.isUnlocked.value)
        assertEquals("", viewModel.uiState.value.passphrase)
        viewModel.cancel()
    }
    }

    @Test
    fun unlockWithPassphrase_withIncorrectPassphrase_failsAndShowsError() {
        runTest {
        precreateVault()
        val viewModel = createViewModel()

        viewModel.onPassphraseChanged("WrongPassword#999")
        viewModel.unlockWithPassphrase()
        testScheduler.advanceUntilIdle()

        assertFalse(lockManager.isUnlocked.value)
        assertNotNull(viewModel.uiState.value.errorMessage)
        viewModel.cancel()
    }
    }

    @Test
    fun unlockWithPassphrase_whenThrottled_blocksAttempt() {
        runTest {
        precreateVault()
        // Force 3 consecutive failures to trigger throttling
        repeat(3) {
            attemptLimiter.recordFailure()
        }
        assertTrue(attemptLimiter.isThrottled())

        val viewModel = createViewModel()
        testScheduler.runCurrent()

        assertTrue(viewModel.uiState.value.remainingThrottleSeconds > 0L)

        // Attempt unlock while throttled
        viewModel.onPassphraseChanged(validPassphrase)
        viewModel.unlockWithPassphrase()
        testScheduler.runCurrent()

        // Still locked because throttle prevented execution
        assertFalse(lockManager.isUnlocked.value)

        viewModel.cancel()
    }
    }

    @Test
    fun biometricUnlock_withInvalidatedKey_showsInvalidatedMessage() {
        runTest {
        precreateVault()
        // Enable biometric on the vault
        val sessionResult = vaultKeyManager.unlockWithPassphrase(validPassphrase.toCharArray())
        val session = (sessionResult as CryptoResult.Success).data
        val cipherResult = vaultKeyManager.prepareBiometricEncryptCipher()
        val cipher = (cipherResult as CryptoResult.Success).data
        vaultKeyManager.enableBiometricUnlock(session, cipher)
        session.lock()

        // Set fake biometric to return KeyInvalidated
        fakeBiometric.decryptResult = BiometricResult.KeyInvalidated

        val viewModel = createViewModel()
        viewModel.triggerBiometricPrompt(
            activity = null,
            title = "Unlock",
            subtitle = null,
            negativeButtonText = "Cancel",
        )
        testScheduler.advanceUntilIdle()

        assertFalse(lockManager.isUnlocked.value)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("invalidated") == true ||
            viewModel.uiState.value.errorMessage?.contains("changed") == true)
        viewModel.cancel()
    }
    }
}

