package com.clipvault.app.features.totp

import com.clipvault.app.MainDispatcherRule
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.features.clips.FakeSecureClipboardClearer
import com.clipvault.app.features.vault.FakeVaultRepository
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.SecureNotePayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
class AuthenticatorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var vaultRepository: FakeVaultRepository
    private lateinit var lockManager: LockManager
    private lateinit var clipboardHelper: FakeClipboardHelper
    private lateinit var secureClipboardClearer: FakeSecureClipboardClearer
    private lateinit var securityPreferences: FakeSecurityPreferences
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var totpEngine: TotpEngine
    private var autoTimeFlag: Boolean = true

    private val secretA = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Before
    fun setUp() = runBlocking {
        val tempDir = tempFolder.newFolder("authenticator_vm_test")
        timeProvider = FakeTimeProvider(59_000L)
        vaultRepository = FakeVaultRepository()
        clipboardHelper = FakeClipboardHelper()
        secureClipboardClearer = FakeSecureClipboardClearer()
        securityPreferences = FakeSecurityPreferences()
        totpEngine = TotpEngine(timeProvider)
        autoTimeFlag = true

        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = FakeKeystoreProvider(),
            aesGcmCipher = cipher,
            keyDerivation = keyDeriv,
            attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider),
            secureRandom = SecureRandom(),
        )
        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = securityPreferences,
            timeProvider = timeProvider,
            scope = TestScope(testDispatcher),
            ioDispatcher = testDispatcher,
        )
        lockManager.onUnlocked(VaultSession(SecretBytes(ByteArray(32) { 0x11 }), cipher, keyDeriv))
    }

    private fun createViewModel(): AuthenticatorViewModel = AuthenticatorViewModel(
        vaultRepository = vaultRepository,
        lockManager = lockManager,
        clipboardHelper = clipboardHelper,
        secureClipboardClearer = secureClipboardClearer,
        securityPreferences = securityPreferences,
        totpEngine = totpEngine,
        timeProvider = timeProvider,
        autoTimeChecker = AutoTimeChecker { autoTimeFlag },
        defaultDispatcher = testDispatcher,
    )

    @Test
    fun loadAccounts_batchesOver100_sortsFavoritesFirst_andCountsCorrupted() {
        runTest(testDispatcher) {
        // Add non-login entry (ignored)
        vaultRepository.createEntry(VaultEntryType.SECURE_NOTE, "Memo", SecureNotePayload("hello"))
        // Add login without TOTP (ignored)
        vaultRepository.createEntry(VaultEntryType.LOGIN, "NoTotp", LoginPayload(username = "none"))
        // Add corrupted login entry (counted)
        val corruptId = (
            vaultRepository.createEntry(
                VaultEntryType.LOGIN,
                "Broken",
                LoginPayload(totpSecret = secretA),
            ) as VaultResult.Success
            ).data
        vaultRepository.setCorrupted(corruptId, true)

        // Add login with invalid Base32 (counted in corruptedCount)
        vaultRepository.createEntry(
            VaultEntryType.LOGIN,
            "InvalidSecret",
            LoginPayload(totpSecret = "NOT_VALID_1234"),
        )

        // Add 60 valid TOTP logins (> 2 batches of 25), including favorites & mixed titles
        val alphaId = (
            vaultRepository.createEntry(
                VaultEntryType.LOGIN,
                "Alpha",
                LoginPayload(username = "a@ex.com", totpSecret = secretA, totpIssuer = "AlphaSvc"),
            ) as VaultResult.Success
            ).data
        val zebraFavId = (
            vaultRepository.createEntry(
                VaultEntryType.LOGIN,
                "ZebraFav",
                LoginPayload(username = "z@ex.com", totpSecret = secretA, totpIssuer = "ZebraSvc"),
            ) as VaultResult.Success
            ).data
        vaultRepository.setFavorite(zebraFavId, true)

        for (i in 1..60) {
            vaultRepository.createEntry(
                VaultEntryType.LOGIN,
                "Account-$i",
                LoginPayload(username = "u$i@ex.com", totpSecret = secretA),
            )
        }

        autoTimeFlag = false
        val viewModel = createViewModel()
        viewModel.loadAccounts()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isAutoTimeEnabled)
        assertEquals(62, state.totalCount)
        assertEquals(2, state.corruptedCount)
        // Favorite sorts first despite "ZebraFav" > "Alpha"
        assertEquals(zebraFavId, state.items.first().entryId)
        assertTrue(state.items.any { it.entryId == alphaId })

        // In-memory search matches title, issuer, and username
        viewModel.setSearchActive(true)
        viewModel.setSearchQuery("AlphaSvc")
        assertEquals(listOf(alphaId), viewModel.uiState.value.items.map { it.entryId })

        viewModel.setSearchActive(false)
        assertEquals(62, viewModel.uiState.value.items.size)
    }
    }

    @Test
    fun copyCode_schedulesClearCapped_marksUsed_andRevealAutoHides() {
        runTest(testDispatcher) {
        val entryId = (
            vaultRepository.createEntry(
                VaultEntryType.LOGIN,
                "GitHub",
                LoginPayload(username = "dev", totpSecret = secretA, totpIssuer = "GitHub"),
            ) as VaultResult.Success
            ).data

        securityPreferences.setClearDelay(ClearDelay.MIN_2)
        val viewModel = createViewModel()
        viewModel.loadAccounts()
        advanceUntilIdle()

        val item = viewModel.uiState.value.items.single()
        val snap = viewModel.snapshotFor(item, timeProvider.nowMillis())!!

        viewModel.copyCode(entryId, snap.code)
        advanceUntilIdle()

        assertEquals(snap.code, clipboardHelper.lastCopiedText)
        assertTrue(clipboardHelper.lastCopiedSensitive)
        assertEquals(ClearDelay.MIN_2, secureClipboardClearer.lastScheduledDelay)
        assertEquals(R.string.snackbar_copied_clears_2m, viewModel.uiState.value.snackbarMessageRes)

        val updated = (vaultRepository.getEntry(entryId) as VaultResult.Success).data
        assertNotNull(updated.lastUsedAt)

        // Reveal auto-hides after 30s
        viewModel.toggleRevealCode(entryId)
        assertTrue(viewModel.uiState.value.revealedIds.contains(entryId))
        advanceTimeBy(AuthenticatorViewModel.REVEAL_TIMEOUT_MILLIS + 1)
        assertFalse(viewModel.uiState.value.revealedIds.contains(entryId))
    }
    }

    @Test
    fun lockingVault_closesHandlesAndClearsItems() {
        runTest(testDispatcher) {
        vaultRepository.createEntry(
            VaultEntryType.LOGIN,
            "GitHub",
            LoginPayload(username = "dev", totpSecret = secretA),
        )
        val viewModel = createViewModel()
        viewModel.loadAccounts()
        advanceUntilIdle()

        val handle = viewModel.uiState.value.items.single().handle
        assertFalse(handle.isClosed)

        lockManager.lock()
        advanceUntilIdle()

        assertTrue(handle.isClosed)
        assertTrue(viewModel.uiState.value.isLocked)
        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertEquals(0, viewModel.uiState.value.totalCount)
        assertNull(viewModel.snapshotFor(AuthenticatorItem(1L, "X", null, null, false, TotpConfig(), handle), 59_000L))
    }
    }
}

