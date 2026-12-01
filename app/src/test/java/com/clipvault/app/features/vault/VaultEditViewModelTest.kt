package com.clipvault.app.features.vault

import androidx.lifecycle.SavedStateHandle
import com.clipvault.app.MainDispatcherRule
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
import com.clipvault.app.features.totp.OtpAuthError
import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpEditValidationError
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.data.local.FakeHealthPreferences
import com.clipvault.app.data.local.FakeSecurityPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
class VaultEditViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeRepository: FakeVaultRepository
    private lateinit var lockManager: LockManager
    private lateinit var fakeHealthPreferences: FakeHealthPreferences

    @Before
    fun setUp() = runBlocking {
        val tempDir = tempFolder.newFolder("vault_edit_test")
        val timeProvider = FakeTimeProvider()
        val fakeSecurityPreferences = FakeSecurityPreferences()
        fakeHealthPreferences = FakeHealthPreferences()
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
    }

    @Test
    fun createPath_initializesEmptyStateForType() {
        val handle = SavedStateHandle(mapOf("type" to "CARD"))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )

        val state = viewModel.uiState.value
        assertEquals(VaultEntryType.CARD, state.formState.type)
        assertEquals("", state.formState.title)
        assertFalse(state.isDirty)
    }

    @Test
    fun updatePath_loadsExistingEntry() {
        runTest(testDispatcher) {
        val createResult = fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Existing Login",
            payload = LoginPayload(username = "bob", password = "secretPassword"),
        )
        val id = (createResult as VaultResult.Success).data

        val handle = SavedStateHandle(mapOf("id" to id))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )
        testScheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(id, state.entryId)
        assertEquals("Existing Login", state.formState.title)
        assertEquals("bob", state.formState.username)
        assertEquals("secretPassword", state.formState.password)
        assertFalse(state.isDirty)
    }
    }

    @Test
    fun dirtyTracking_and_discardDialog() {
        val handle = SavedStateHandle(mapOf("type" to "LOGIN"))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )

        assertFalse(viewModel.onBackRequested())

        viewModel.updateForm { it.copy(title = "Modified") }
        assertTrue(viewModel.uiState.value.isDirty)
        assertTrue(viewModel.onBackRequested())
        assertTrue(viewModel.uiState.value.showDiscardDialog)

        viewModel.confirmDiscard()
        assertFalse(viewModel.uiState.value.showDiscardDialog)
        assertEquals("", viewModel.uiState.value.formState.title)
    }

    @Test
    fun validation_emptyTitleBlocksSave() {
        runTest(testDispatcher) {
        val handle = SavedStateHandle(mapOf("type" to "LOGIN"))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )

        var saved = false
        viewModel.save(
            onSuccess = { saved = true },
            onLocked = {},
        )
        testScheduler.advanceUntilIdle()

        assertFalse(saved)
        assertNotNull(viewModel.uiState.value.titleError)
    }
    }

    @Test
    fun luhnWarning_isAdvisory_and_doesNotBlockSave() {
        runTest(testDispatcher) {
        val handle = SavedStateHandle(mapOf("type" to "CARD"))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )

        // Invalid Luhn card number: 4111 1111 1111 1112
        viewModel.updateForm {
            it.copy(
                title = "My Visa",
                cardNumber = "4111 1111 1111 1112",
            )
        }

        assertTrue(viewModel.uiState.value.luhnWarning)

        var savedId: Long? = null
        viewModel.save(
            onSuccess = { savedId = it },
            onLocked = {},
        )
        testScheduler.advanceUntilIdle()

        // Saving succeeds despite Luhn warning
        assertNotNull(savedId)
        val created = fakeRepository.getEntry(savedId!!)
        assertTrue(created is VaultResult.Success)
    }
    }

    @Test
    fun lockEvent_discardsDraftImmediately() {
        runTest(testDispatcher) {
        val handle = SavedStateHandle(mapOf("type" to "LOGIN"))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )

        viewModel.updateForm {
            it.copy(title = "Draft Title", password = "SensitiveDraftPassword")
        }
        assertEquals("SensitiveDraftPassword", viewModel.uiState.value.formState.password)

        lockManager.lock()
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isLocked)
        assertEquals("", viewModel.uiState.value.formState.password)
        assertEquals("", viewModel.uiState.value.formState.title)
    }
    }

    @Test
    fun savedStateHandle_containsOnlyPrimitiveIds_neverSecretsOrDrafts() {
        val handle = SavedStateHandle(mapOf("id" to 42L, "type" to "LOGIN"))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )

        // User enters confidential secrets
        viewModel.updateForm {
            it.copy(
                title = "Account",
                password = "HighlyConfidentialPassword!#@",
                totpSecret = "JBSWY3DPEHPK3PXP",
            )
        }

        // Verify that SavedStateHandle strictly contains only 'id' and 'type'
        val keys = handle.keys()
        assertEquals(setOf("id", "type"), keys)
        assertNull(handle.get<String>("password"))
        assertNull(handle.get<String>("totpSecret"))
        assertNull(handle.get<String>("formState"))
    }

    @Test
    fun save_createLogin_setsPasswordChangedAt() {
        runTest(testDispatcher) {
        val handle = SavedStateHandle(mapOf("type" to "LOGIN"))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )

        viewModel.updateForm {
            it.copy(
                title = "New Service",
                username = "alice",
                password = "InitialPassword123!",
            )
        }

        var savedId: Long? = null
        viewModel.save(
            onSuccess = { savedId = it },
            onLocked = {},
        )
        testScheduler.advanceUntilIdle()

        assertNotNull(savedId)
        val entry = (fakeRepository.getEntry(savedId!!) as VaultResult.Success).data
        val payload = entry.payload as LoginPayload
        assertNotNull(payload.passwordChangedAt)
        assertTrue(payload.passwordChangedAt!! > 0L)
    }
    }

    @Test
    fun save_editLogin_samePassword_preservesPasswordChangedAt() {
        runTest(testDispatcher) {
        val initialTimestamp = 1_000_000L
        val createResult = fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Service",
            payload = LoginPayload(
                username = "alice",
                password = "Password123!",
                passwordChangedAt = initialTimestamp,
            ),
        )
        val id = (createResult as VaultResult.Success).data

        val handle = SavedStateHandle(mapOf("id" to id))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )
        testScheduler.advanceUntilIdle()

        // Edit title only, password unchanged
        viewModel.updateForm { it.copy(title = "Service Updated") }

        viewModel.save(onSuccess = {}, onLocked = {})
        testScheduler.advanceUntilIdle()

        val updated = (fakeRepository.getEntry(id) as VaultResult.Success).data
        val payload = updated.payload as LoginPayload
        assertEquals(initialTimestamp, payload.passwordChangedAt)
        assertTrue(fakeHealthPreferences.clearPasswordIgnoresCalls.isEmpty())
    }
    }

    @Test
    fun save_editLogin_newPassword_updatesPasswordChangedAt_andClearsIgnores() {
        runTest(testDispatcher) {
        val initialTimestamp = 1_000_000L
        val createResult = fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Service",
            payload = LoginPayload(
                username = "alice",
                password = "OldPassword123!",
                passwordChangedAt = initialTimestamp,
            ),
        )
        val id = (createResult as VaultResult.Success).data

        val handle = SavedStateHandle(mapOf("id" to id))
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = handle,
        )
        testScheduler.advanceUntilIdle()

        // Edit password
        viewModel.updateForm { it.copy(password = "BrandNewPassword2026!") }

        viewModel.save(onSuccess = {}, onLocked = {})
        testScheduler.advanceUntilIdle()

        val updated = (fakeRepository.getEntry(id) as VaultResult.Success).data
        val payload = updated.payload as LoginPayload
        assertNotNull(payload.passwordChangedAt)
        assertTrue(payload.passwordChangedAt!! > initialTimestamp)
        assertEquals(listOf(id), fakeHealthPreferences.clearPasswordIgnoresCalls)
    }
    }

    @Test
    fun totp_otpAuthImport_populatesFormOffersBlankTitleAndNeverOverwritesTitle() {
        runTest(testDispatcher) {
        val clipboard = FakeClipboardHelper().apply {
            currentClipText = "otpauth://totp/GitHub:alice@ex.com" +
                "?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&algorithm=SHA256&digits=8&period=60"
        }
        val testTime = FakeTimeProvider(59_000L)
        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = SavedStateHandle(mapOf("type" to "LOGIN")),
            clipboardHelper = clipboard,
            totpEngine = TotpEngine(testTime),
        )

        viewModel.onPasteTotpFromClipboard()
        val state = viewModel.uiState.value
        assertTrue(state.totpImportedFromLink)
        assertEquals("JBSWY3DPEHPK3PXP", state.formState.totpSecret)
        assertEquals("GitHub", state.formState.totpIssuer)
        assertEquals(TotpAlgorithm.SHA256, state.formState.totpAlgorithm)
        assertEquals(8, state.formState.totpDigits)
        assertEquals("60", state.formState.totpPeriodText)
        assertTrue(state.totpShortSecretWarning)
        assertNull(state.totpValidationError)
        assertEquals("GitHub", state.totpSuggestedTitle)
        assertNotNull(state.totpPreviewSnapshot)

        // Apply suggested title only when blank
        viewModel.onApplySuggestedTitle("GitHub")
        assertEquals("GitHub", viewModel.uiState.value.formState.title)
        assertNull(viewModel.uiState.value.totpSuggestedTitle)

        // Non-blank title is never offered overwrite on new paste
        viewModel.onTotpInputChanged(
            "otpauth://totp/Cloudflare:ops@ex.com?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=Cloudflare",
        )
        assertEquals("GitHub", viewModel.uiState.value.formState.title)
        assertNull(viewModel.uiState.value.totpSuggestedTitle)
        assertFalse(viewModel.uiState.value.totpShortSecretWarning)

        // Invalid HOTP link fails cleanly
        viewModel.onTotpInputChanged("otpauth://hotp/Test?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
        assertEquals(
            TotpEditValidationError.UriParse(OtpAuthError.NOT_SUPPORTED_HOTP),
            viewModel.uiState.value.totpValidationError,
        )
    }
    }

    @Test
    fun totp_editPreservesPasswordChangedAt_removeResets_andLockWipesDraft() {
        runTest(testDispatcher) {
        val initialTimestamp = 1_000_000L
        val id = (
            fakeRepository.createEntry(
                type = VaultEntryType.LOGIN,
                title = "Work SSO",
                payload = LoginPayload(
                    username = "alice",
                    password = "StablePassword#2026",
                    passwordChangedAt = initialTimestamp,
                ),
            ) as VaultResult.Success
            ).data

        val viewModel = VaultEditViewModel(
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            healthPreferences = fakeHealthPreferences,
            savedStateHandle = SavedStateHandle(mapOf("id" to id)),
            totpEngine = TotpEngine(FakeTimeProvider(59_000L)),
        )
        testScheduler.advanceUntilIdle()

        // Add TOTP secret & save -> passwordChangedAt stays untouched
        viewModel.onTotpInputChanged("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
        viewModel.save(onSuccess = {}, onLocked = {})
        testScheduler.advanceUntilIdle()

        val afterAdd = (fakeRepository.getEntry(id) as VaultResult.Success).data.payload as LoginPayload
        assertEquals(initialTimestamp, afterAdd.passwordChangedAt)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", afterAdd.totpSecret)

        // Remove authenticator resets fields & saves cleanly without altering passwordChangedAt
        viewModel.onRemoveAuthenticator()
        assertEquals("", viewModel.uiState.value.formState.totpSecret)
        assertNull(viewModel.uiState.value.totpPreviewSnapshot)

        // Populate draft again then lock vault -> draft WIPED immediately
        viewModel.onTotpInputChanged("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
        lockManager.lock()
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isLocked)
        assertEquals("", viewModel.uiState.value.formState.totpSecret)
        assertNull(viewModel.uiState.value.totpPreviewSnapshot)
    }
    }
}

