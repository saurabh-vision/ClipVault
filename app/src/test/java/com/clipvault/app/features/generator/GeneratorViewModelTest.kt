package com.clipvault.app.features.generator

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.FakeGeneratorPreferences
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.features.clips.FakeSecureClipboardClearer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GeneratorViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var preferences: FakeGeneratorPreferences
    private lateinit var wordlistRepo: FakeWordlistRepository
    private lateinit var clipboardHelper: FakeClipboardHelper
    private lateinit var clearer: FakeSecureClipboardClearer
    private lateinit var securityPreferences: FakeSecurityPreferences
    private lateinit var engine: GeneratorEngine
    private lateinit var viewModel: GeneratorViewModel

    @Before
    fun setUp() {
        preferences = FakeGeneratorPreferences()
        wordlistRepo = FakeWordlistRepository()
        clipboardHelper = FakeClipboardHelper()
        clearer = FakeSecureClipboardClearer()
        securityPreferences = FakeSecurityPreferences(
            initialSettings = SecuritySettings(clearDelay = ClearDelay.SEC_30),
        )
        engine = GeneratorEngine()

        viewModel = GeneratorViewModel(
            generatorPreferences = preferences,
            wordlistRepository = wordlistRepo,
            clipboardHelper = clipboardHelper,
            secureClipboardClearer = clearer,
            securityPreferences = securityPreferences,
            generatorEngine = engine,
        )
    }

    @Test
    fun initialLoad_generatesPassword() {
        runTest {
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(GeneratorMode.PASSWORD, state.mode)
        assertEquals(20, state.generatedValue.length)
        assertTrue(state.entropyBits > 80.0)
        assertNull(state.validationError)
        assertFalse(state.isWordlistLoading)
    }
    }

    @Test
    fun setMode_switchesToPassphraseAndGenerates() {
        runTest {
        advanceUntilIdle()

        viewModel.setMode(GeneratorMode.PASSPHRASE)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(GeneratorMode.PASSPHRASE, state.mode)
        val words = state.generatedValue.split("-")
        assertEquals(5, words.size)
    }
    }

    @Test
    fun updatePasswordOptions_updatesPreferencesAndRegenerates() {
        runTest {
        advanceUntilIdle()

        val newOpts = PasswordOptions(length = 32, includeSymbols = false)
        viewModel.updatePasswordOptions(newOpts)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(32, state.generatedValue.length)
        assertEquals(32, state.passwordOptions.length)
        assertFalse(state.passwordOptions.includeSymbols)
    }
    }

    @Test
    fun regenerate_producesNewSecret() {
        runTest {
        advanceUntilIdle()

        val firstSecret = viewModel.uiState.value.generatedValue
        viewModel.regenerate()
        advanceUntilIdle()

        val secondSecret = viewModel.uiState.value.generatedValue
        assertNotEquals(firstSecret, secondSecret)
    }
    }

    @Test
    fun copyToClipboard_copiesSensitiveAndSchedulesClear() {
        runTest {
        advanceUntilIdle()

        val secret = viewModel.uiState.value.generatedValue
        viewModel.copyToClipboard()
        advanceUntilIdle()

        assertEquals(secret, clipboardHelper.lastCopiedText)
        assertTrue(clipboardHelper.lastCopiedSensitive)

        assertEquals(1, clearer.scheduleCount)
        assertNotNull(clearer.lastScheduledHash)
        assertEquals(ClearDelay.SEC_30, clearer.lastScheduledDelay)
        assertEquals(ClearDelay.SEC_30, viewModel.uiState.value.copiedSnackbarDelay)

        viewModel.dismissSnackbar()
        assertNull(viewModel.uiState.value.copiedSnackbarDelay)
    }
    }

    @Test
    fun resetToDefaults_restoresDefaultState() {
        runTest {
        advanceUntilIdle()

        viewModel.updatePasswordOptions(PasswordOptions(length = 64))
        advanceUntilIdle()
        assertEquals(64, viewModel.uiState.value.passwordOptions.length)

        viewModel.resetToDefaults()
        advanceUntilIdle()
        assertEquals(PasswordOptions.DEFAULT_LENGTH, viewModel.uiState.value.passwordOptions.length)
    }
    }
}

