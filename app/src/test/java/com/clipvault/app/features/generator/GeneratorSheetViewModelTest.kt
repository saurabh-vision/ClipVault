package com.clipvault.app.features.generator

import com.clipvault.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GeneratorSheetViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var wordlistRepo: FakeWordlistRepository
    private lateinit var engine: GeneratorEngine
    private lateinit var viewModel: GeneratorSheetViewModel

    @Before
    fun setUp() {
        wordlistRepo = FakeWordlistRepository()
        engine = GeneratorEngine()
        viewModel = GeneratorSheetViewModel(
            generatorEngine = engine,
            wordlistRepository = wordlistRepo,
        )
    }

    @Test
    fun initSheet_passwordMode_generatesPassword() {
        runTest {
        viewModel.initSheet(GeneratorMode.PASSWORD, initialWordCount = 5)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(GeneratorMode.PASSWORD, state.mode)
        assertEquals(20, state.generatedValue.length)
        assertTrue(state.entropyBits > 80.0)
    }
    }

    @Test
    fun initSheet_passphraseMode_generatesConfiguredWords() {
        runTest {
        viewModel.initSheet(GeneratorMode.PASSPHRASE, initialWordCount = 6)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(GeneratorMode.PASSPHRASE, state.mode)
        val words = state.generatedValue.split("-")
        assertEquals(6, words.size)
    }
    }

    @Test
    fun regenerate_updatesGeneratedValue() {
        runTest {
        viewModel.initSheet(GeneratorMode.PASSWORD, initialWordCount = 5)
        advanceUntilIdle()

        val first = viewModel.uiState.value.generatedValue
        viewModel.regenerate()
        advanceUntilIdle()

        val second = viewModel.uiState.value.generatedValue
        assertNotEquals(first, second)
    }
    }

    @Test
    fun wipeSecret_clearsValue() {
        runTest {
        viewModel.initSheet(GeneratorMode.PASSWORD, initialWordCount = 5)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.generatedValue.isNotEmpty())
        viewModel.wipeSecret()
        assertTrue(viewModel.uiState.value.generatedValue.isEmpty())
    }
    }
}

