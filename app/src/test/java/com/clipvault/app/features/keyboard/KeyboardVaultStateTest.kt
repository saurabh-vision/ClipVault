package com.clipvault.app.features.keyboard

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeKeyboardPreferences
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.FakeVaultRepository
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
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
class KeyboardVaultStateTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeDao: FakeClipDao
    private lateinit var fakeKeyboardPreferences: FakeKeyboardPreferences
    private lateinit var fakeRetentionPreferences: FakeRetentionPreferences
    private lateinit var fakeSecurityPreferences: FakeSecurityPreferences
    private lateinit var stateHolder: KeyboardStateHolder
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var clipRepository: DefaultClipRepository
    private lateinit var vaultRepository: FakeVaultRepository
    private lateinit var lockManager: LockManager
    private lateinit var viewModel: KeyboardViewModel
    private val cipher = JcaAesGcmCipher()
    private val keyDeriv = DefaultKeyDerivation()

    @Before
    fun setUp() = runBlocking {
        val tempDir = tempFolder.newFolder("keyboard_vault_test")
        timeProvider = FakeTimeProvider(1_000_000L)
        fakeDao = FakeClipDao()
        fakeKeyboardPreferences = FakeKeyboardPreferences()
        fakeRetentionPreferences = FakeRetentionPreferences()
        fakeSecurityPreferences = FakeSecurityPreferences()
        stateHolder = KeyboardStateHolder()

        val fakeKeystore = FakeKeystoreProvider()
        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = cipher,
            keyDerivation = keyDeriv,
            attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider),
            secureRandom = SecureRandom(),
        )
        vaultKeyManager.createVault("master_password".toCharArray())

        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = TestScope(testDispatcher),
            ioDispatcher = testDispatcher,
        )
        lockManager.lock()

        clipRepository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = fakeRetentionPreferences,
            ioDispatcher = testDispatcher,
        )

        vaultRepository = FakeVaultRepository()

        viewModel = KeyboardViewModel(
            clipRepository = clipRepository,
            keyboardPreferences = fakeKeyboardPreferences,
            keyboardStateHolder = stateHolder,
            timeProvider = timeProvider,
            lockManager = lockManager,
            vaultRepository = vaultRepository,
        )
    }

    private fun unlockVault() {
        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))
    }

    @Test
    fun `when vault is locked, uiState shows locked and summaries are empty`() {
        runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        viewModel.onKeyboardVisibilityChanged(true)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(LockState.Locked, state.vaultLockState)
        assertTrue(state.vaultSummaries.isEmpty())
        collectJob.cancel()
    }
    }

    @Test
    fun `when vault is unlocked and keyboard is visible, uiState displays ranked summaries`() {
        runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        unlockVault()
        viewModel.onKeyboardVisibilityChanged(true)

        val entryId = vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Personal GitHub",
            payload = LoginPayload("octocat", "secret123"),
        )
        assertTrue(entryId is com.clipvault.app.features.vault.VaultResult.Success)

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.vaultLockState is LockState.Unlocked)
        assertEquals(1, state.vaultSummaries.size)
        assertEquals("Personal GitHub", state.vaultSummaries.first().title)

        collectJob.cancel()
    }
    }

    @Test
    fun `tapping entry expands it and fetches decrypted entry`() {
        runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        unlockVault()
        viewModel.onKeyboardVisibilityChanged(true)

        val res = vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Reddit",
            payload = LoginPayload("user1", "pass123"),
        )
        val entryId = (res as com.clipvault.app.features.vault.VaultResult.Success).data
        advanceUntilIdle()

        viewModel.onVaultEntryTapped(entryId)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(entryId, state.expandedEntryId)
        assertNotNull(state.decryptedActionEntry)
        val payload = state.decryptedActionEntry?.payload as? LoginPayload
        assertEquals("user1", payload?.username)
        assertEquals("pass123", payload?.password)

        // Tapping again collapses
        viewModel.onVaultEntryTapped(entryId)
        advanceUntilIdle()

        val stateCollapsed = viewModel.uiState.value
        assertNull(stateCollapsed.expandedEntryId)
        assertNull(stateCollapsed.decryptedActionEntry)

        collectJob.cancel()
    }
    }

    @Test
    fun `onVaultActionClicked commits text directly and marks entry used`() {
        runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        unlockVault()
        viewModel.onKeyboardVisibilityChanged(true)

        val res = vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Service",
            payload = LoginPayload("admin", "pwd"),
        )
        val entryId = (res as com.clipvault.app.features.vault.VaultResult.Success).data
        advanceUntilIdle()

        var committed = ""
        viewModel.onVaultActionClicked("pwd", entryId) { committed = it }
        advanceUntilIdle()

        assertEquals("pwd", committed)

        // Verify entry marked used
        val updated = vaultRepository.getEntry(entryId)
        assertTrue(updated is com.clipvault.app.features.vault.VaultResult.Success)
        assertNotNull((updated as com.clipvault.app.features.vault.VaultResult.Success).data.lastUsedAt)

        collectJob.cancel()
    }
    }

    @Test
    fun `when vault locks, decrypted entry and expanded id are dropped from memory`() {
        runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        unlockVault()
        viewModel.onKeyboardVisibilityChanged(true)

        val res = vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "AWS",
            payload = LoginPayload("root", "key"),
        )
        val entryId = (res as com.clipvault.app.features.vault.VaultResult.Success).data
        advanceUntilIdle()

        viewModel.onVaultEntryTapped(entryId)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.decryptedActionEntry)

        // Lock vault
        lockManager.lock()
        advanceUntilIdle()

        val stateAfterLock = viewModel.uiState.value
        assertEquals(LockState.Locked, stateAfterLock.vaultLockState)
        assertNull(stateAfterLock.expandedEntryId)
        assertNull(stateAfterLock.decryptedActionEntry)

        collectJob.cancel()
    }
    }

    @Test
    fun `closing keyboard or resetting session drops decrypted entry`() {
        runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        unlockVault()
        viewModel.onKeyboardVisibilityChanged(true)

        val res = vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Bank",
            payload = LoginPayload("acc", "pin"),
        )
        val entryId = (res as com.clipvault.app.features.vault.VaultResult.Success).data
        advanceUntilIdle()

        viewModel.onVaultEntryTapped(entryId)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.decryptedActionEntry)

        // Hide keyboard
        viewModel.onKeyboardVisibilityChanged(false)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.expandedEntryId)
        assertNull(viewModel.uiState.value.decryptedActionEntry)

        collectJob.cancel()
    }
    }

    @Test
    fun `onVaultTotpClicked commits current or next code on boundary, marks used, and wipes on collapse`() {
        runTest(testDispatcher) {
        val collectJob = launch { viewModel.uiState.collect() }
        unlockVault()
        viewModel.onKeyboardVisibilityChanged(true)

        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        val loginId = (
            vaultRepository.createEntry(
                type = VaultEntryType.LOGIN,
                title = "GitHub",
                payload = LoginPayload(
                    username = "octocat",
                    password = "pw",
                    totpSecret = secret,
                    totpConfig = TotpConfig(),
                    totpIssuer = "GitHub",
                ),
            ) as com.clipvault.app.features.vault.VaultResult.Success
            ).data

        // Add a second valid login without TOTP; summary ranking works without decrypting collapsed rows
        vaultRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "GitLab",
            payload = LoginPayload("u", "p"),
        )

        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.vaultSummaries.size)

        viewModel.onVaultEntryTapped(loginId)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.hasExpandedTotp)
        assertEquals(30, viewModel.uiState.value.expandedTotpPeriodSeconds)

        val totpEngine = TotpEngine(timeProvider)
        val preview = totpEngine.generatePreview(secret, TotpConfig(), 59_000L).getOrNull()!!

        // At t = 58_000 (2s remaining), keyboard commits CURRENT period's code
        timeProvider.setTime(58_000L)
        var committed = ""
        viewModel.onVaultTotpClicked(loginId) { committed = it }
        advanceUntilIdle()
        assertEquals(preview.code, committed)

        // At t = 59_000 (1s remaining < 2s), keyboard switches to NEXT period's code
        timeProvider.setTime(59_000L)
        committed = ""
        viewModel.onVaultTotpClicked(loginId) { committed = it }
        advanceUntilIdle()
        assertEquals(preview.nextCode, committed)

        // Verify markUsed was recorded
        val updated = (
            vaultRepository.getEntry(loginId) as com.clipvault.app.features.vault.VaultResult.Success
            ).data
        assertNotNull(updated.lastUsedAt)

        // Collapsing clears & wipes TOTP handle so clicking again does nothing
        viewModel.onCollapseVaultEntry()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.hasExpandedTotp)
        committed = ""
        viewModel.onVaultTotpClicked(loginId) { committed = it }
        assertEquals("", committed)

        collectJob.cancel()
    }
    }
}
