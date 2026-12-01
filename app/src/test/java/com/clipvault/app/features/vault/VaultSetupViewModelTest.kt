package com.clipvault.app.features.vault

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.security.BiometricAvailability
import com.clipvault.app.security.FakeBiometricAuthenticator
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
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
class VaultSetupViewModelTest {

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
    private lateinit var appScope: CoroutineScope

    @Before
    fun setUp() {
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
        storageDir = tempFolder.newFolder("vault_setup_test")
        timeProvider = FakeTimeProvider()
        fakeKeystore = FakeKeystoreProvider()
        fakeBiometric = FakeBiometricAuthenticator(availability = BiometricAvailability.AVAILABLE)
        securityPreferences = FakeSecurityPreferences()

        val cipher = JcaAesGcmCipher()
        val keyDerivation = DefaultKeyDerivation(testDispatcher)
        val attemptLimiter = PassphraseAttemptLimiter(storageDir, timeProvider)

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

    @After
    fun tearDown() {
        lockManager.cancel()
        appScope.cancel()
    }

    private fun createViewModel(): VaultSetupViewModel {
        return VaultSetupViewModel(
            vaultKeyManager = vaultKeyManager,
            biometricAuthenticator = fakeBiometric,
            lockManager = lockManager,
            defaultDispatcher = testDispatcher,
        )
    }

    @Test
    fun step1_acknowledgementRequiredBeforeProceeding() {
        runTest {
        val viewModel = createViewModel()
        assertEquals(VaultSetupStep.EXPLAIN, viewModel.uiState.value.currentStep)
        assertFalse(viewModel.uiState.value.isAcknowledged)

        // Try proceeding without ack -> stays on step 1
        viewModel.proceedToCreatePassphrase()
        assertEquals(VaultSetupStep.EXPLAIN, viewModel.uiState.value.currentStep)

        // Check ack -> proceed
        viewModel.setAcknowledged(true)
        assertTrue(viewModel.uiState.value.isAcknowledged)

        viewModel.proceedToCreatePassphrase()
        assertEquals(VaultSetupStep.CREATE_PASSPHRASE, viewModel.uiState.value.currentStep)
    }
    }

    @Test
    fun step2_passphraseMismatch_showsError() {
        runTest {
        val viewModel = createViewModel()
        viewModel.setAcknowledged(true)
        viewModel.proceedToCreatePassphrase()

        viewModel.onPassphraseChanged("StrongPass123!@#")
        viewModel.onConfirmPassphraseChanged("DifferentPass123!@#")

        viewModel.createVault()
        testScheduler.advanceUntilIdle()

        assertEquals("Passphrases do not match", viewModel.uiState.value.errorMessage)
        assertFalse(vaultKeyManager.isVaultSetUp())
    }
    }

    @Test
    fun step2_weakPassphrase_showsError() {
        runTest {
        val viewModel = createViewModel()
        viewModel.setAcknowledged(true)
        viewModel.proceedToCreatePassphrase()

        viewModel.onPassphraseChanged("short")
        viewModel.onConfirmPassphraseChanged("short")

        viewModel.createVault()
        testScheduler.advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.errorMessage)
        assertFalse(vaultKeyManager.isVaultSetUp())
    }
    }

    @Test
    fun step2_strongPassphrase_createsVault_andOffersBiometricWhenAvailable() {
        runTest {
        val viewModel = createViewModel()
        viewModel.setAcknowledged(true)
        viewModel.proceedToCreatePassphrase()

        val strongPass = "CorrectHorseBatteryStaple#99"
        viewModel.onPassphraseChanged(strongPass)
        viewModel.onConfirmPassphraseChanged(strongPass)

        viewModel.createVault(iterations = 1000)
        testScheduler.advanceUntilIdle()

        assertTrue(vaultKeyManager.isVaultSetUp())
        // Since biometric is AVAILABLE, advances to BIOMETRIC_OFFER
        assertEquals(VaultSetupStep.BIOMETRIC_OFFER, viewModel.uiState.value.currentStep)

        // Skip biometric completes unlock
        viewModel.skipBiometric()
        testScheduler.advanceUntilIdle()

        assertTrue(lockManager.state.value is LockState.Unlocked)
    }
    }

    @Test
    fun step2_strongPassphrase_unlocksDirectly_whenBiometricUnavailable() {
        runTest {
        fakeBiometric.availability = BiometricAvailability.NO_HARDWARE
        val viewModel = createViewModel()
        viewModel.setAcknowledged(true)
        viewModel.proceedToCreatePassphrase()

        val strongPass = "CorrectHorseBatteryStaple#99"
        viewModel.onPassphraseChanged(strongPass)
        viewModel.onConfirmPassphraseChanged(strongPass)

        viewModel.createVault(iterations = 1000)
        testScheduler.advanceUntilIdle()

        assertTrue(vaultKeyManager.isVaultSetUp())
        assertTrue(lockManager.state.value is LockState.Unlocked)
    }
    }

    @Test
    fun step2_applySuggestedPassphrase_setsBothFieldsAndReveals() {
        runTest {
        val viewModel = createViewModel()
        viewModel.setAcknowledged(true)
        viewModel.proceedToCreatePassphrase()

        val suggested = "correct-horse-battery-staple-dragon-7"
        viewModel.applySuggestedPassphrase(suggested)

        val state = viewModel.uiState.value
        assertEquals(suggested, state.passphrase)
        assertEquals(suggested, state.confirmPassphrase)
        assertTrue(state.isPassphraseVisible)
        assertTrue(state.isConfirmVisible)
        assertTrue(state.strengthResult?.isAcceptable == true)
    }
    }
}

