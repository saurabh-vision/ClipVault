package com.clipvault.app.features.vault

import androidx.lifecycle.SavedStateHandle
import com.clipvault.app.MainDispatcherRule
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.features.clips.FakeSecureClipboardClearer
import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import com.clipvault.app.security.LockManager
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import com.clipvault.app.features.clips.NoOpSecureClipboardClearer
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.features.keyboard.CaptureCoordinator
import com.clipvault.app.features.keyboard.CaptureEvent
import com.clipvault.app.features.keyboard.CapturedClip
import com.clipvault.app.features.keyboard.FakeClipboardSource
import com.clipvault.app.features.keyboard.KeyboardStateHolder
import com.clipvault.app.features.keyboard.SkipReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class VaultDetailViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeRepository: FakeVaultRepository
    private lateinit var fakeClipboard: FakeClipboardHelper
    private lateinit var lockManager: LockManager
    private lateinit var viewModel: VaultDetailViewModel
    private var testEntryId: Long = 0L

    // Objects for testing own-write exclusion
    private lateinit var fakeClipDao: FakeClipDao
    private lateinit var captureCoordinator: CaptureCoordinator

    @Before
    fun setUp() = runBlocking {
        val tempDir = tempFolder.newFolder("vault_detail_test")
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
        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = TestScope(testDispatcher),
            ioDispatcher = testDispatcher,
        )

        // Unlock the vault session so tests can access decrypted data
        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))

        fakeRepository = FakeVaultRepository()
        fakeClipboard = FakeClipboardHelper()

        val createResult = fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Personal Vault Login",
            payload = LoginPayload(
                username = "alice@example.com",
                password = "SuperSecretPassword#123",
            ),
        )
        testEntryId = (createResult as VaultResult.Success).data

        // Setup capture pipeline to verify own-write prevention
        fakeClipDao = FakeClipDao()
        val classifier = DefaultClipClassifier()
        val clipRepo = DefaultClipRepository(
            clipDao = fakeClipDao,
            classifier = classifier,
            timeProvider = timeProvider,
            retentionPreferences = FakeRetentionPreferences(),
            ioDispatcher = testDispatcher,
        )
        val capturePrefs = FakeCapturePreferences().apply { setAutoCaptureEnabled(true) }
        captureCoordinator = CaptureCoordinator(
            clipboardSource = FakeClipboardSource(),
            capturePreferences = capturePrefs,
            keyboardStateHolder = KeyboardStateHolder(),
            clipboardHelper = fakeClipboard,
            clipRepository = clipRepo,
            timeProvider = timeProvider,
            classifier = classifier,
            ioDispatcher = testDispatcher,
        )

        viewModel = VaultDetailViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            clipboardHelper = fakeClipboard,
            secureClipboardClearer = NoOpSecureClipboardClearer(),
            securityPreferences = fakeSecurityPreferences,
            savedStateHandle = SavedStateHandle(mapOf("id" to testEntryId)),
        )
    }

    @Test
    fun loadsEntry_successfully() {
        runTest(testDispatcher) {
        viewModel.loadEntry(testEntryId)
        testScheduler.advanceUntilIdle()
        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertNotNull(state.entry)
        assertEquals("Personal Vault Login", state.entry?.title)
    }
    }

    @Test
    fun revealToggle_autoHidesAfter30Seconds() {
        runTest(testDispatcher) {
        viewModel.toggleFieldReveal("password")
        assertTrue(viewModel.uiState.value.revealedFields.contains("password"))

        // Advance 29 seconds -> still revealed
        advanceTimeBy(29_000L)
        assertTrue(viewModel.uiState.value.revealedFields.contains("password"))

        // Advance past 30 seconds -> automatically hidden
        advanceTimeBy(2_000L)
        assertFalse(viewModel.uiState.value.revealedFields.contains("password"))
    }
    }

    @Test
    fun copyField_marksSensitivity_and_suppressesClipboardHistoryCapture() {
        runTest(testDispatcher) {
        val secretPass = "SuperSecretPassword#123"

        // 1. Copy secret password
        viewModel.copyField(secretPass, isSensitive = true)

        assertEquals(secretPass, fakeClipboard.lastCopiedText)
        assertTrue(fakeClipboard.lastCopiedSensitive)

        // 2. Feed the copied text into CaptureCoordinator
        val captureResult = captureCoordinator.processClip(CapturedClip(secretPass))

        // 3. Must be skipped with OWN_WRITE reason and never persisted in Room DB
        assertEquals(CaptureEvent.Skipped(SkipReason.OWN_WRITE), captureResult)
        assertEquals(0, fakeClipDao.allClips.size)
    }
    }

    @Test
    fun copyField_nonSecret_marksSensitiveFalse() {
        runTest(testDispatcher) {
        viewModel.copyField("alice@example.com", isSensitive = false)
        assertEquals("alice@example.com", fakeClipboard.lastCopiedText)
        assertFalse(fakeClipboard.lastCopiedSensitive)
    }
    }

    @Test
    fun lockEvent_clearsDecryptedStateImmediately() {
        runTest(testDispatcher) {
        viewModel.toggleFieldReveal("password")
        assertTrue(viewModel.uiState.value.revealedFields.contains("password"))

        lockManager.lock()
        testScheduler.advanceUntilIdle()

        assertNull(viewModel.uiState.value.entry)
        assertTrue(viewModel.uiState.value.revealedFields.isEmpty())
    }
    }

    @Test
    fun totpDetail_generatesSnapshot_copiesWithCapAndSnackbar_andClearsOnLock() {
        runTest(testDispatcher) {
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        val totpEntryId = (
            fakeRepository.createEntry(
                type = VaultEntryType.LOGIN,
                title = "Cloudflare",
                payload = LoginPayload(
                    username = "ops@ex.com",
                    password = "pw",
                    totpSecret = secret,
                    totpConfig = TotpConfig(algorithm = TotpAlgorithm.SHA256, digits = 8, periodSeconds = 60),
                    totpIssuer = "Cloudflare",
                ),
            ) as VaultResult.Success
            ).data

        val testPrefs = FakeSecurityPreferences().apply { setClearDelay(ClearDelay.MIN_2) }
        val testClearer = FakeSecureClipboardClearer()
        val testTime = FakeTimeProvider(59_000L)
        val detailVm = VaultDetailViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            clipboardHelper = fakeClipboard,
            secureClipboardClearer = testClearer,
            securityPreferences = testPrefs,
            savedStateHandle = SavedStateHandle(mapOf("id" to totpEntryId)),
            timeProvider = testTime,
            totpEngine = TotpEngine(testTime),
        )
        testScheduler.advanceUntilIdle()

        val state = detailVm.uiState.value
        assertTrue(state.hasValidTotp)
        assertEquals("Cloudflare", state.totpIssuer)
        assertEquals(8, state.totpConfig.digits)

        val snapshot = detailVm.generateTotpSnapshot(59_000L)!!
        assertEquals(8, snapshot.code.length)

        detailVm.copyTotpCode(snapshot.code)
        testScheduler.advanceUntilIdle()
        assertEquals(snapshot.code, fakeClipboard.lastCopiedText)
        assertTrue(fakeClipboard.lastCopiedSensitive)
        assertEquals(ClearDelay.MIN_2, testClearer.lastScheduledDelay)
        assertEquals(R.string.snackbar_copied_clears_2m, detailVm.uiState.value.userMessageRes)

        lockManager.lock()
        testScheduler.advanceUntilIdle()
        assertFalse(detailVm.uiState.value.hasValidTotp)
        assertNull(detailVm.generateTotpSnapshot(59_000L))
    }
    }
}

