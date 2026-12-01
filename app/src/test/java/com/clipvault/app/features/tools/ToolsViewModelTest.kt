package com.clipvault.app.features.tools

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ToolsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeDao: FakeClipDao
    private lateinit var fakeClipboardHelper: FakeClipboardHelper
    private lateinit var repository: DefaultClipRepository
    private lateinit var viewModel: ToolsViewModel

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        fakeClipboardHelper = FakeClipboardHelper()
        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = FakeTimeProvider(1_000_000L),
            retentionPreferences = FakeRetentionPreferences(),
            ioDispatcher = testDispatcher,
        )
        viewModel = ToolsViewModel(
            toolsEngine = ToolsEngine(testDispatcher),
            clipboardHelper = fakeClipboardHelper,
            clipRepository = repository,
        )
    }

    @Test
    fun initialState_doesNotAutoReadClipboardAndIsEmpty() {
        runTest(testDispatcher) {
        fakeClipboardHelper.currentClipText = "secret clipboard content"
        val initial = viewModel.uiState.value
        assertEquals("", initial.inputText)
        assertNull(initial.selectedTool)
        assertNull(initial.result)
    }
    }

    @Test
    fun pasteInputSelectToolAndChain_updatesStatsAndResultInRam() {
        runTest(testDispatcher) {
        fakeClipboardHelper.currentClipText = "  hello world  "
        viewModel.onPasteFromClipboard()
        advanceUntilIdle()
        assertEquals("  hello world  ", viewModel.uiState.value.inputText)

        viewModel.onSelectTool(TextTool.TRIM)
        advanceUntilIdle()
        val trimmed = viewModel.uiState.value
        assertEquals(ToolResult.Success("hello world"), trimmed.result)
        assertTrue(trimmed.canCopyOrShare)
        assertTrue(trimmed.canSaveAsNewClip)
        assertTrue(trimmed.canUseResultAsInput)

        viewModel.onUseResultAsInput()
        advanceUntilIdle()
        val chained = viewModel.uiState.value
        assertEquals("hello world", chained.inputText)
        assertNull(chained.selectedTool)
        assertNull(chained.result)

        viewModel.onSelectTool(TextTool.UPPERCASE)
        advanceUntilIdle()
        viewModel.onCopyResult()
        assertEquals("HELLO WORLD", fakeClipboardHelper.lastCopiedText)
        assertEquals(ToolsTransientMessage.COPIED, viewModel.uiState.value.transientMessage)

        viewModel.onSaveResultAsNewClip()
        advanceUntilIdle()
        val saved = fakeDao.observeActive().first()
        assertEquals(1, saved.size)
        assertEquals("HELLO WORLD", saved[0].content)
        assertEquals(ClipSource.MANUAL, saved[0].source)
        assertEquals(ToolsTransientMessage.SAVED_AS_CLIP, viewModel.uiState.value.transientMessage)
    }
    }

    @Test
    fun jsonValidate_disablesSaveAsClipAndClearWipesAllState() {
        runTest(testDispatcher) {
        viewModel.onInputChange("{\"k\":1}")
        viewModel.onSelectTool(TextTool.JSON_VALIDATE)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue((state.result as? ToolResult.Success)?.isValidationOnly == true)
        assertFalse(state.canSaveAsNewClip)
        assertFalse(state.canUseResultAsInput)

        viewModel.onClearSession()
        val cleared = viewModel.uiState.value
        assertEquals("", cleared.inputText)
        assertNull(cleared.selectedTool)
        assertNull(cleared.result)
        assertEquals(0, cleared.stats.characters)
    }
    }

    @Test
    fun pasteFromEmptyClipboard_emitsEmptyMessage() {
        runTest(testDispatcher) {
        fakeClipboardHelper.currentClipText = null
        viewModel.onPasteFromClipboard()
        assertEquals(ToolsTransientMessage.CLIPBOARD_EMPTY, viewModel.uiState.value.transientMessage)
        viewModel.onTransientMessageShown()
        assertNull(viewModel.uiState.value.transientMessage)
    }
    }
}

