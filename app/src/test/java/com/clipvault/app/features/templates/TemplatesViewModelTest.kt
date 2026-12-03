package com.clipvault.app.features.templates

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.dao.FakeTemplateDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TemplatesViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var dao: FakeTemplateDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var repository: DefaultTemplateRepository
    private lateinit var clipboardHelper: FakeClipboardHelper
    private lateinit var viewModel: TemplatesViewModel

    @Before
    fun setUp() {
        dao = FakeTemplateDao()
        timeProvider = FakeTimeProvider()
        repository = DefaultTemplateRepository(dao, timeProvider)
        clipboardHelper = FakeClipboardHelper()

        viewModel = TemplatesViewModel(
            repository = repository,
            clipboardHelper = clipboardHelper,
        )
    }

    @Test
    fun onSaveTemplate_createsNewTemplate() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            awaitItem() // initial

            viewModel.onOpenEditor(null)
            assertTrue(awaitItem().isEditorOpen)

            viewModel.onSaveTemplate("Quick Reply", "Hello {Name}", isFavorite = true)
            testDispatcher.scheduler.advanceUntilIdle()

            // After save, the editor closes and list updates
            val closedState = awaitItem()
            assertFalse(closedState.isEditorOpen)

            val all = repository.getAllSync()
            assertEquals(1, all.size)
            assertEquals("Quick Reply", all[0].title)
            assertTrue(all[0].isFavorite)
        }
    }
    }

    @Test
    fun onToggleFavoritesOnly_updatesFilterState() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            assertFalse(awaitItem().favoritesOnly)

            viewModel.onToggleFavoritesOnly()
            assertTrue(awaitItem().favoritesOnly)

            viewModel.onToggleFavoritesOnly()
            assertFalse(awaitItem().favoritesOnly)
        }
    }
    }

    @Test
    fun onDeleteAndUndo_restoresDeletedTemplate() {
        runTest(testDispatcher) {
        repository.createTemplate("To Delete", "Body to delete")
        testDispatcher.scheduler.advanceUntilIdle()

        val item = repository.getAllSync().first()
        viewModel.onDeleteTemplate(item)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(0, repository.getAllSync().size)

        viewModel.onUndoDelete()
        testDispatcher.scheduler.advanceUntilIdle()

        val restored = repository.getAllSync()
        assertEquals(1, restored.size)
        assertEquals("To Delete", restored[0].title)
    }
    }

    @Test
    fun onCopyRendered_copiesToClipboardAndMarksUsed() {
        runTest(testDispatcher) {
        val id = repository.createTemplate("Greeting", "Hello").getOrThrow()
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onCopyRendered("Hello World", id)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("Hello World", clipboardHelper.lastCopiedText)
        val updated = repository.getTemplateSync(id)
        assertEquals(1, updated?.useCount)
    }
    }

    @Test
    fun onInsertExamples_loadsExampleTemplates() {
        runTest(testDispatcher) {
        viewModel.onInsertExamples()
        testDispatcher.scheduler.advanceUntilIdle()

        val all = repository.getAllSync()
        assertEquals(8, all.size)
    }
    }
}
