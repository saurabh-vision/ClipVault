package com.clipvault.app.features.keyboard

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeKeyboardPreferences
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import com.clipvault.app.features.tools.TextTool
import com.clipvault.app.features.tools.ToolResult
import com.clipvault.app.features.tools.ToolsEngine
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
class KeyboardToolsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeDao: FakeClipDao
    private lateinit var fakeKeyboardPreferences: FakeKeyboardPreferences
    private lateinit var fakeCapturePreferences: FakeCapturePreferences
    private lateinit var fakeRetentionPreferences: FakeRetentionPreferences
    private lateinit var stateHolder: KeyboardStateHolder
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var repository: DefaultClipRepository
    private lateinit var viewModel: KeyboardViewModel

    private val baseNow = 1_000_000_000L

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        fakeKeyboardPreferences = FakeKeyboardPreferences()
        fakeCapturePreferences = FakeCapturePreferences()
        fakeRetentionPreferences = FakeRetentionPreferences()
        stateHolder = KeyboardStateHolder()
        timeProvider = FakeTimeProvider(baseNow)

        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = fakeRetentionPreferences,
            ioDispatcher = testDispatcher,
        )

        viewModel = KeyboardViewModel(
            clipRepository = repository,
            keyboardPreferences = fakeKeyboardPreferences,
            keyboardStateHolder = stateHolder,
            timeProvider = timeProvider,
            capturePreferences = fakeCapturePreferences,
            toolsEngine = ToolsEngine(testDispatcher),
        )
    }

    private suspend fun insertClip(
        id: Long,
        content: String,
        isSensitive: Boolean = false,
        expiresAt: Long? = null,
        updatedAt: Long = baseNow,
    ) {
        fakeDao.insert(
            ClipEntity(
                id = id,
                content = content,
                contentHash = "hash_$id",
                type = ClipType.TEXT,
                source = ClipSource.MANUAL,
                isSensitive = isSensitive,
                expiresAt = expiresAt,
                createdAt = updatedAt,
                updatedAt = updatedAt,
            ),
        )
    }

    @Test
    fun toolsTab_showsAtMostFiveActiveNonSensitiveNonExpiredClipsAndTransformsOnSelect() {
        runTest(testDispatcher) {
        insertClip(1L, "Sensitive secret", isSensitive = true, updatedAt = baseNow + 90)
        insertClip(2L, "Already expired", expiresAt = baseNow - 1, updatedAt = baseNow + 80)
        for (i in 3L..9L) {
            insertClip(i, "  clip $i  ", updatedAt = baseNow + i)
        }

        viewModel.onKeyboardVisibilityChanged(true)
        viewModel.onTabSelected(KeyboardTab.TOOLS)
        stateHolder.updateContext(KeyboardInputContext(isPasswordField = false))

        var pastedText: String? = null
        viewModel.uiState.test {
            advanceUntilIdle()
            val initial = expectMostRecentItem()
            assertEquals(5, initial.toolsClips.size)
            assertEquals(9L, initial.toolsClips.first().id)
            assertEquals(9L, initial.selectedToolsClipId)
            assertEquals(TextTool.UPPERCASE, initial.selectedQuickTool)
            assertEquals(ToolResult.Success("  CLIP 9  "), initial.toolsResult)

            viewModel.onToolsClipSelected(5L)
            viewModel.onQuickToolSelected(TextTool.TRIM)
            advanceUntilIdle()

            val updated = expectMostRecentItem()
            assertEquals(5L, updated.selectedToolsClipId)
            assertEquals(TextTool.TRIM, updated.selectedQuickTool)
            assertEquals(ToolResult.Success("clip 5"), updated.toolsResult)
            assertFalse(updated.toolsPreviewTooLong)

            viewModel.onPasteToolsResult { text -> pastedText = text }
            advanceUntilIdle()
            assertEquals("clip 5", pastedText)
            assertEquals(baseNow, fakeDao.observeActive().first().first { it.id == 5L }.lastUsedAt)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun toolsTab_disablesPasteAboveTenThousandCharsAndHidesInPasswordOrExcludedApp() {
        runTest(testDispatcher) {
        insertClip(1L, "a".repeat(10_001), updatedAt = baseNow)
        viewModel.onKeyboardVisibilityChanged(true)
        viewModel.onTabSelected(KeyboardTab.TOOLS)
        stateHolder.updateContext(KeyboardInputContext(isPasswordField = false, sourcePackage = "com.example.chat"))

        var pasted = false
        viewModel.uiState.test {
            advanceUntilIdle()
            val tooLongState = expectMostRecentItem()
            assertTrue(tooLongState.toolsPreviewTooLong)
            viewModel.onPasteToolsResult { pasted = true }
            assertFalse(pasted)

            stateHolder.updateContext(KeyboardInputContext(isPasswordField = true))
            advanceUntilIdle()
            val passwordState = expectMostRecentItem()
            assertTrue(passwordState.toolsClips.isEmpty())
            assertNull(passwordState.toolsResult)

            stateHolder.updateContext(KeyboardInputContext(isPasswordField = false, sourcePackage = "com.bank.app"))
            fakeCapturePreferences.setHideClipsInExcludedApps(true)
            fakeCapturePreferences.setExcludedPackages(setOf("com.bank.app"))
            advanceUntilIdle()
            val excludedState = expectMostRecentItem()
            assertTrue(excludedState.isExcludedAppHidden)
            assertTrue(excludedState.toolsClips.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
    }
}

