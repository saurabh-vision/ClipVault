package com.clipvault.app.features.clips

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.FakeSearchPreferences
import com.clipvault.app.data.local.entity.ClipSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class ClipboardViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeDao: FakeClipDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var fakeRetentionPreferences: FakeRetentionPreferences
    private lateinit var repository: DefaultClipRepository
    private lateinit var fakeSearchPreferences: FakeSearchPreferences
    private lateinit var savedStateHandle: SavedStateHandle
    private lateinit var viewModel: ClipboardViewModel

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        timeProvider = FakeTimeProvider(1_000_000L)
        fakeRetentionPreferences = FakeRetentionPreferences()
        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = fakeRetentionPreferences,
            ioDispatcher = testDispatcher,
        )
        fakeSearchPreferences = FakeSearchPreferences()
        savedStateHandle = SavedStateHandle()
        viewModel = ClipboardViewModel(
            clipRepository = repository,
            searchPreferences = fakeSearchPreferences,
            retentionPreferences = fakeRetentionPreferences,
            timeProvider = timeProvider,
            savedStateHandle = savedStateHandle,
            tickerFlow = flowOf(1_000_000L),
        )
    }

    @Test
    fun uiState_initialStateLoadsClipsAndCounts() {
        runTest(testDispatcher) {
        val save = repository.saveClip("First clip", ClipSource.MANUAL)
        val clipId = (save as SaveResult.Created).id

        viewModel.uiState.test {
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertFalse(state.isLoading)
            assertEquals(1, state.clips.size)
            assertEquals(clipId, state.clips[0].id)
            assertEquals(ClipFilter.ALL, state.filter)
            assertFalse(state.isSelectionMode)
            assertEquals(1, state.counts.activeCount)
            assertEquals(0, state.counts.trashCount)
        }
    }
    }

    @Test
    fun filterChange_switchesClipsAndClearsSelection() {
        runTest(testDispatcher) {
        repository.saveClip("Regular text", ClipSource.MANUAL)
        val save2 = repository.saveClip("Favorite text", ClipSource.MANUAL)
        val id2 = (save2 as SaveResult.Created).id
        repository.setFavorite(id2, true)

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(2, state.clips.size)

            viewModel.onToggleSelection(id2)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.selectedIds.contains(id2))
            assertTrue(state.isSelectionMode)

            viewModel.onFilterChange(ClipFilter.FAVORITES)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(ClipFilter.FAVORITES, state.filter)
            assertEquals(1, state.clips.size)
            assertEquals(id2, state.clips[0].id)
            assertTrue(state.selectedIds.isEmpty())
            assertFalse(state.isSelectionMode)
        }
    }
    }

    @Test
    fun selectionActions_toggleSelectAllAndClear() {
        runTest(testDispatcher) {
        val id1 = (repository.saveClip("Item 1", ClipSource.MANUAL) as SaveResult.Created).id
        val id2 = (repository.saveClip("Item 2", ClipSource.MANUAL) as SaveResult.Created).id

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(2, state.clips.size)

            viewModel.onToggleSelection(id1)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(setOf(id1), state.selectedIds)
            assertTrue(state.isSelectionMode)

            viewModel.onSelectAll()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(setOf(id1, id2), state.selectedIds)

            viewModel.onClearSelection()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.selectedIds.isEmpty())
            assertFalse(state.isSelectionMode)
        }
    }
    }

    @Test
    fun trashSelected_andUndoTrash_movesToTrashAndRestores() {
        runTest(testDispatcher) {
        val id1 = (repository.saveClip("Item to trash", ClipSource.MANUAL) as SaveResult.Created).id

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(1, state.clips.size)

            viewModel.onToggleSelection(id1)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.selectedIds.contains(id1))

            viewModel.onTrashSelected()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.userMessage is UiMessage.MovedToTrash)
            val movedMsg = state.userMessage as UiMessage.MovedToTrash
            assertEquals(1, movedMsg.count)
            assertEquals(listOf(id1), movedMsg.ids)
            assertTrue(state.clips.isEmpty())
            assertEquals(0, state.counts.activeCount)
            assertEquals(1, state.counts.trashCount)

            viewModel.onUndoTrash()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.userMessage is UiMessage.Restored)
            assertEquals(1, state.clips.size)
            assertEquals(id1, state.clips[0].id)
            assertEquals(1, state.counts.activeCount)
            assertEquals(0, state.counts.trashCount)
        }
    }
    }

    @Test
    fun emptyTrash_removesAllTrashedClips() {
        runTest(testDispatcher) {
        val id = (repository.saveClip("To be trashed", ClipSource.MANUAL) as SaveResult.Created).id
        repository.moveToTrash(listOf(id))

        viewModel.onFilterChange(ClipFilter.TRASH)

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(1, state.clips.size)
            assertEquals(ClipFilter.TRASH, state.filter)

            viewModel.onEmptyTrash()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(UiMessage.TrashEmptied, state.userMessage)
            assertTrue(state.clips.isEmpty())
            assertEquals(0, state.counts.trashCount)

            viewModel.onUserMessageShown()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertNull(state.userMessage)
        }
    }
    }

    @Test
    fun onClipClick_togglesSelectionWhenInSelectionMode_marksUsedOtherwise() {
        runTest(testDispatcher) {
        val id = (repository.saveClip("Clickable clip", ClipSource.MANUAL) as SaveResult.Created).id
        val clip = repository.getById(id)!!

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(1, state.clips.size)

            viewModel.onClipClick(clip)
            advanceUntilIdle()
            val usedClip = repository.getById(id)
            assertTrue((usedClip?.lastUsedAt ?: 0) > 0)

            viewModel.onToggleSelection(id)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.isSelectionMode)

            viewModel.onClipClick(clip)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertFalse(state.isSelectionMode)
            assertTrue(state.selectedIds.isEmpty())
        }
    }
    }

    @Test
    fun onAddClip_savesClipAndEmitsInHistory() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertTrue(state.clips.isEmpty())

            viewModel.onAddClip("Manually entered clip")
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(1, state.clips.size)
            assertEquals("Manually entered clip", state.clips[0].content)
            assertEquals(ClipSource.MANUAL, state.clips[0].source)
        }
    }
    }

    @Test
    fun singleClipActions_trashRestoreAndDelete() {
        runTest(testDispatcher) {
        val id = (repository.saveClip("Single action item", ClipSource.MANUAL) as SaveResult.Created).id

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(1, state.clips.size)

            viewModel.onTrashClip(id)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.clips.isEmpty())
            assertEquals(1, state.counts.trashCount)
            assertTrue(state.userMessage is UiMessage.MovedToTrash)

            viewModel.onRestoreClip(id)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(1, state.clips.size)
            assertEquals(0, state.counts.trashCount)
            assertTrue(state.userMessage is UiMessage.Restored)

            viewModel.onTrashClip(id)
            advanceUntilIdle()

            viewModel.onDeleteClipPermanently(id)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(0, state.counts.trashCount)
            assertTrue(state.userMessage is UiMessage.DeletedPermanently)
        }
    }
    }

    @Test
    fun onShowCopiedMessage_setsCopiedMessage() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            advanceUntilIdle()
            viewModel.onShowCopiedMessage()
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertEquals(UiMessage.Copied, state.userMessage)
        }
    }
    }

    @Test
    fun search_debouncedQueryFiltersClips() {
        runTest(testDispatcher) {
        repository.saveClip("Compose search testing", ClipSource.MANUAL)
        repository.saveClip("Room database schema", ClipSource.MANUAL)

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(2, state.clips.size)

            viewModel.onSearchQueryChange("search")
            // Before debounce (250ms), clips not yet filtered
            advanceTimeBy(100L)
            state = expectMostRecentItem()
            assertEquals("search", state.searchQuery)
            assertTrue(state.isSearching)

            // After debounce delay, search query triggers filter
            advanceTimeBy(200L)
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(1, state.clips.size)
            assertEquals("Compose search testing", state.clips.first().content)
            assertEquals(listOf("search"), state.matchedTerms)
        }
    }
    }

    @Test
    fun submitSearch_instantExecutionAndSavesToRecent() {
        runTest(testDispatcher) {
        repository.saveClip("Kotlin multiplatform", ClipSource.MANUAL)
        repository.saveClip("Flutter mobile app", ClipSource.MANUAL)

        viewModel.uiState.test {
            advanceUntilIdle()
            viewModel.onSubmitSearch("Kotlin")
            advanceUntilIdle()

            val state = expectMostRecentItem()
            assertEquals(1, state.clips.size)
            assertEquals("Kotlin multiplatform", state.clips.first().content)
            assertTrue(state.recentSearches.contains("Kotlin"))
        }
    }
    }

    @Test
    fun search_clearingSearchRestoresAllClipsImmediately() {
        runTest(testDispatcher) {
        repository.saveClip("Item 1", ClipSource.MANUAL)
        repository.saveClip("Item 2", ClipSource.MANUAL)

        viewModel.uiState.test {
            advanceUntilIdle()
            viewModel.onSubmitSearch("Item 1")
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(1, state.clips.size)

            viewModel.onClearSearch()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(2, state.clips.size)
            assertFalse(state.isSearching)
        }
    }
    }

    @Test
    fun onSearchQueryChange_cancelsSelectionMode() {
        runTest(testDispatcher) {
        val save = repository.saveClip("Item for selection", ClipSource.MANUAL)
        val id = (save as SaveResult.Created).id

        viewModel.uiState.test {
            advanceUntilIdle()
            viewModel.onToggleSelection(id)
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertTrue(state.isSelectionMode)

            viewModel.onSearchQueryChange("any query")
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertFalse(state.isSelectionMode)
            assertTrue(state.selectedIds.isEmpty())
        }
    }
    }

    @Test
    fun recentSearches_removeAndClearOperations() {
        runTest(testDispatcher) {
        viewModel.onSubmitSearch("query1")
        viewModel.onSubmitSearch("query2")

        viewModel.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(listOf("query2", "query1"), state.recentSearches)

            viewModel.onRemoveRecentSearch("query1")
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertEquals(listOf("query2"), state.recentSearches)

            viewModel.onClearRecentSearches()
            advanceUntilIdle()
            state = expectMostRecentItem()
            assertTrue(state.recentSearches.isEmpty())
        }
    }
    }

    @Test
    fun savedStateHandle_restoresSearchQuery() {
        runTest(testDispatcher) {
        val restoredHandle = SavedStateHandle(mapOf(ClipboardViewModel.KEY_SEARCH_QUERY to "restoredQuery"))
        val restoredVm = ClipboardViewModel(
            clipRepository = repository,
            searchPreferences = fakeSearchPreferences,
            retentionPreferences = fakeRetentionPreferences,
            timeProvider = timeProvider,
            savedStateHandle = restoredHandle,
            tickerFlow = flowOf(1_000_000L),
        )

        restoredVm.uiState.test {
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertEquals("restoredQuery", state.searchQuery)
            assertTrue(state.isSearching)
        }
    }
    }

    @Test
    fun uiState_otpClipDisappearsAfterExpiry_whenTickerFires() {
        runTest(testDispatcher) {
        val now = 1_000_000L
        val tickerFlow = MutableSharedFlow<Long>(replay = 1)
        tickerFlow.emit(now)

        val vm = ClipboardViewModel(
            clipRepository = repository,
            searchPreferences = fakeSearchPreferences,
            retentionPreferences = fakeRetentionPreferences,
            timeProvider = timeProvider,
            savedStateHandle = SavedStateHandle(),
            tickerFlow = tickerFlow,
        )

        fakeDao.insert(
            com.clipvault.app.data.local.entity.ClipEntity(
                id = 0,
                content = "987654",
                contentHash = "otp987",
                type = com.clipvault.app.data.local.entity.ClipType.OTP,
                source = ClipSource.MANUAL,
                createdAt = now,
                updatedAt = now,
                expiresAt = now + 30_000L,
            ),
        )

        vm.uiState.test {
            advanceUntilIdle()
            var state = expectMostRecentItem()
            assertEquals(1, state.clips.size)
            assertEquals("987654", state.clips[0].content)

            // Advance time and tick past expiry (+60s)
            timeProvider.setTime(now + 60_000L)
            tickerFlow.emit(now + 60_000L)
            advanceUntilIdle()

            state = expectMostRecentItem()
            // Clip has expired and is automatically filtered out of active UI view
            assertTrue(state.clips.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun pinnedFilterAndSearchComposition_returnsMatchingPinnedClips() {
        runTest(testDispatcher) {
            val pinnedId = (repository.saveClip("Pinned alpha clip", ClipSource.MANUAL) as SaveResult.Created).id
            repository.setPinned(pinnedId, true)
            repository.saveClip("Unpinned alpha clip", ClipSource.MANUAL)

            viewModel.uiState.test {
                advanceUntilIdle()
                viewModel.onFilterChange(ClipFilter.PINNED)
                advanceUntilIdle()

                var state = expectMostRecentItem()
                assertEquals(1, state.clips.size)
                assertEquals("Pinned alpha clip", state.clips[0].content)

                viewModel.onSubmitSearch("alpha")
                advanceUntilIdle()

                state = expectMostRecentItem()
                assertEquals(1, state.clips.size)
                assertEquals(pinnedId, state.clips[0].id)
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun onUpdateClipContent_updatesTextInPlace() {
        runTest(testDispatcher) {
            val id = (repository.saveClip("Original text", ClipSource.MANUAL) as SaveResult.Created).id

            viewModel.uiState.test {
                advanceUntilIdle()
                viewModel.onUpdateClipContent(id, "Updated text")
                advanceUntilIdle()

                val state = expectMostRecentItem()
                assertEquals(1, state.clips.size)
                assertEquals("Updated text", state.clips[0].content)
                cancelAndIgnoreRemainingEvents()
            }
        }
    }
}

