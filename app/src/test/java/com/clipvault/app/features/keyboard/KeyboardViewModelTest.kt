package com.clipvault.app.features.keyboard

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeKeyboardPreferences
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyboardViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeDao: FakeClipDao
    private lateinit var fakeKeyboardPreferences: FakeKeyboardPreferences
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
        )
    }

    private suspend fun insertClip(
        id: Long,
        content: String,
        type: com.clipvault.app.data.local.entity.ClipType = com.clipvault.app.data.local.entity.ClipType.TEXT,
        isPinned: Boolean = false,
        isFavorite: Boolean = false,
        isSensitive: Boolean = false,
        updatedAt: Long = baseNow,
    ) {
        fakeDao.insert(
            ClipEntity(
                id = id,
                content = content,
                contentHash = "hash_$id",
                type = type,
                source = ClipSource.MANUAL,
                isPinned = isPinned,
                isFavorite = isFavorite,
                isSensitive = isSensitive,
                createdAt = updatedAt,
                updatedAt = updatedAt,
            ),
        )
    }

    @Test
    fun uiState_hiddenKeyboard_emitsEmptyClips() {
        runTest(testDispatcher) {
        insertClip(1, "Hello Clip")
        viewModel.onKeyboardVisibilityChanged(false)

        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            val state = expectMostRecentItem()
            assertTrue(state.clips.isEmpty())
            assertEquals(false, state.isKeyboardVisible)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun uiState_passwordField_suppressesAllClips() {
        runTest(testDispatcher) {
        insertClip(1, "Secret Account Number")
        viewModel.onKeyboardVisibilityChanged(true)
        stateHolder.updateContext(KeyboardInputContext(isPasswordField = true))

        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            val state = expectMostRecentItem()
            assertTrue(state.inputContext.isPasswordField)
            assertTrue(state.clips.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun uiState_visibleNormalField_emitsRankedClips() {
        runTest(testDispatcher) {
        insertClip(1, "Note 1", updatedAt = baseNow - 2000L)
        insertClip(2, "Note 2", updatedAt = baseNow - 1000L)
        viewModel.onKeyboardVisibilityChanged(true)
        stateHolder.updateContext(KeyboardInputContext(isPasswordField = false))

        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            val state = expectMostRecentItem()
            assertEquals(2, state.clips.size)
            assertEquals(2L, state.clips[0].id)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun uiState_limitsTo50Items() {
        runTest(testDispatcher) {
        for (i in 1..65) {
            insertClip(i.toLong(), "Clip $i", updatedAt = baseNow + i)
        }
        viewModel.onKeyboardVisibilityChanged(true)
        stateHolder.updateContext(KeyboardInputContext(isPasswordField = false))

        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            val state = expectMostRecentItem()
            assertEquals(50, state.clips.size)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun uiState_filterChips_filtersClips() {
        runTest(testDispatcher) {
        insertClip(1, "Normal Clip")
        insertClip(2, "Pinned Clip", isPinned = true)
        insertClip(3, "Favorite Clip", isFavorite = true)
        insertClip(4, "123456", type = com.clipvault.app.data.local.entity.ClipType.OTP)
        insertClip(5, "https://example.com", type = com.clipvault.app.data.local.entity.ClipType.URL)

        viewModel.onKeyboardVisibilityChanged(true)

        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()

            viewModel.onFilterSelected(KeyboardFilter.RECENT)
            testScheduler.advanceUntilIdle()
            assertEquals(5, expectMostRecentItem().clips.size)

            viewModel.onFilterSelected(KeyboardFilter.PINNED)
            testScheduler.advanceUntilIdle()
            val pinned = expectMostRecentItem().clips
            assertEquals(1, pinned.size)
            assertEquals(2L, pinned[0].id)

            viewModel.onFilterSelected(KeyboardFilter.FAVORITES)
            testScheduler.advanceUntilIdle()
            val favs = expectMostRecentItem().clips
            assertEquals(1, favs.size)
            assertEquals(3L, favs[0].id)

            viewModel.onFilterSelected(KeyboardFilter.OTP)
            testScheduler.advanceUntilIdle()
            val otps = expectMostRecentItem().clips
            assertEquals(1, otps.size)
            assertEquals(4L, otps[0].id)

            viewModel.onFilterSelected(KeyboardFilter.LINKS)
            testScheduler.advanceUntilIdle()
            val links = expectMostRecentItem().clips
            assertEquals(1, links.size)
            assertEquals(5L, links[0].id)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun onClipTapped_normalClip_commitsDirectly() {
        runTest(testDispatcher) {
        insertClip(1, "Pasteable Text")
        viewModel.onKeyboardVisibilityChanged(true)

        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            val clip = expectMostRecentItem().clips.first()

            var committedText: String? = null
            viewModel.onClipTapped(clip) { text ->
                committedText = text
            }
            testScheduler.advanceUntilIdle()

            assertEquals("Pasteable Text", committedText)
            assertNull(expectMostRecentItem().sensitiveConfirmClipId)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun onClipTapped_sensitiveClip_requiresConfirmation() {
        runTest(testDispatcher) {
        insertClip(1, "Sensitive Password", isSensitive = true)
        viewModel.onKeyboardVisibilityChanged(true)

        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            val clip = expectMostRecentItem().clips.first()

            var committedText: String? = null
            viewModel.onClipTapped(clip) { text ->
                committedText = text
            }
            testScheduler.advanceUntilIdle()

            assertNull(committedText)
            assertEquals(1L, expectMostRecentItem().sensitiveConfirmClipId)

            viewModel.onConfirmSensitivePaste(clip) { text ->
                committedText = text
            }
            testScheduler.advanceUntilIdle()

            assertEquals("Sensitive Password", committedText)
            assertNull(expectMostRecentItem().sensitiveConfirmClipId)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun tabSelection_andResetSession() {
        runTest(testDispatcher) {
        viewModel.onTabSelected(KeyboardTab.VAULT)
        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            assertEquals(KeyboardTab.VAULT, expectMostRecentItem().selectedTab)

            viewModel.resetSession()
            testScheduler.advanceUntilIdle()
            assertEquals(KeyboardTab.CLIPS, expectMostRecentItem().selectedTab)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun shiftState_andCharacterCommit_revertsShift() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            assertEquals(ShiftState.OFF, expectMostRecentItem().shiftState)

            viewModel.onShiftTap()
            testScheduler.advanceUntilIdle()
            assertEquals(ShiftState.ONCE, expectMostRecentItem().shiftState)

            var committed: String? = null
            viewModel.onCharacterTyped("H") { committed = it }
            testScheduler.advanceUntilIdle()

            assertEquals("H", committed)
            assertEquals(ShiftState.OFF, expectMostRecentItem().shiftState)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun doubleTapShift_withinWindow_activatesCapsLock() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()

            viewModel.onShiftTap()
            testScheduler.advanceUntilIdle()
            assertEquals(ShiftState.ONCE, expectMostRecentItem().shiftState)

            timeProvider.advanceTimeBy(150L)
            viewModel.onShiftTap()
            testScheduler.advanceUntilIdle()
            assertEquals(ShiftState.CAPS_LOCK, expectMostRecentItem().shiftState)

            viewModel.onCharacterTyped("A") {}
            testScheduler.advanceUntilIdle()
            assertEquals(ShiftState.CAPS_LOCK, viewModel.uiState.value.shiftState)

            timeProvider.advanceTimeBy(500L)
            viewModel.onShiftTap()
            testScheduler.advanceUntilIdle()
            assertEquals(ShiftState.OFF, expectMostRecentItem().shiftState)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun layerSwitching_updatesLayerState() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            assertEquals(LayerState.LETTERS, expectMostRecentItem().layerState)

            viewModel.onLayerSwitch("?123")
            testScheduler.advanceUntilIdle()
            assertEquals(LayerState.SYMBOLS_1, expectMostRecentItem().layerState)

            viewModel.onLayerSwitch("ABC")
            testScheduler.advanceUntilIdle()
            assertEquals(LayerState.LETTERS, expectMostRecentItem().layerState)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun doubleSpace_triggersPeriodReplacement() {
        runTest(testDispatcher) {
        var spaces = 0
        var periods = 0

        viewModel.onSpace(
            doubleSpacePeriodEnabled = true,
            commitAction = { spaces++ },
            replaceWithPeriodAction = { periods++ },
        )
        assertEquals(1, spaces)
        assertEquals(0, periods)

        timeProvider.advanceTimeBy(200L)
        viewModel.onSpace(
            doubleSpacePeriodEnabled = true,
            commitAction = { spaces++ },
            replaceWithPeriodAction = { periods++ },
        )
        assertEquals(1, spaces)
        assertEquals(1, periods)
    }
    }

    @Test
    fun togglePanelExpanded_togglesState() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            assertFalse(expectMostRecentItem().isPanelExpanded)

            viewModel.togglePanelExpanded()
            testScheduler.advanceUntilIdle()
            assertTrue(expectMostRecentItem().isPanelExpanded)

            viewModel.togglePanelExpanded()
            testScheduler.advanceUntilIdle()
            assertFalse(expectMostRecentItem().isPanelExpanded)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun updateInputContext_phoneField_activatesNumericLayer() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            testScheduler.advanceUntilIdle()
            assertEquals(LayerState.LETTERS, expectMostRecentItem().layerState)

            viewModel.updateInputContext(KeyboardInputContext(isPhoneField = true))
            testScheduler.advanceUntilIdle()
            assertEquals(LayerState.NUMERIC, expectMostRecentItem().layerState)

            viewModel.updateInputContext(KeyboardInputContext(isPhoneField = false))
            testScheduler.advanceUntilIdle()
            assertEquals(LayerState.LETTERS, expectMostRecentItem().layerState)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun captureEvents_savedAndMerged_showsCaptureFeedbackAndResets() {
        runTest(testDispatcher) {
        val fakeClipboard = FakeClipboardSource()
        val fakeCapturePrefs = FakeCapturePreferences()
        val coordinator = CaptureCoordinator(
            clipboardSource = fakeClipboard,
            capturePreferences = fakeCapturePrefs,
            keyboardStateHolder = stateHolder,
            clipboardHelper = FakeClipboardHelper(),
            clipRepository = repository,
            timeProvider = timeProvider,
            classifier = DefaultClipClassifier(),
            ioDispatcher = testDispatcher,
        )

        val vmWithCapture = KeyboardViewModel(
            clipRepository = repository,
            keyboardPreferences = fakeKeyboardPreferences,
            keyboardStateHolder = stateHolder,
            timeProvider = timeProvider,
            captureCoordinator = coordinator,
            capturePreferences = fakeCapturePrefs,
        )

        vmWithCapture.uiState.test {
            testScheduler.runCurrent()
            assertNull(expectMostRecentItem().captureFeedback)

            coordinator.processClip(CapturedClip("Capture One"))
            testScheduler.runCurrent()
            assertEquals(CaptureFeedback.SAVED, expectMostRecentItem().captureFeedback)

            testScheduler.advanceTimeBy(1500L)
            testScheduler.runCurrent()
            assertNull(expectMostRecentItem().captureFeedback)

            timeProvider.advanceTimeBy(2000L)
            coordinator.processClip(CapturedClip("Capture One"))
            testScheduler.runCurrent()
            assertEquals(CaptureFeedback.UPDATED, expectMostRecentItem().captureFeedback)

            testScheduler.advanceTimeBy(1500L)
            testScheduler.runCurrent()
            assertNull(expectMostRecentItem().captureFeedback)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun captureState_paused_updatesIsCapturePaused() {
        runTest(testDispatcher) {
        val fakeCapturePrefs = FakeCapturePreferences()
        val vmWithCapture = KeyboardViewModel(
            clipRepository = repository,
            keyboardPreferences = fakeKeyboardPreferences,
            keyboardStateHolder = stateHolder,
            timeProvider = timeProvider,
            capturePreferences = fakeCapturePrefs,
        )

        vmWithCapture.uiState.test {
            testScheduler.advanceUntilIdle()
            assertFalse(expectMostRecentItem().isCapturePaused)

            fakeCapturePrefs.setPauseCaptureUntil(baseNow + 60_000L)
            testScheduler.advanceUntilIdle()
            assertTrue(expectMostRecentItem().isCapturePaused)

            fakeCapturePrefs.setPauseCaptureUntil(null)
            testScheduler.advanceUntilIdle()
            assertFalse(expectMostRecentItem().isCapturePaused)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun vaultLockState_reflectsLockState() {
        runTest(testDispatcher) {
        viewModel.uiState.test {
            assertEquals(com.clipvault.app.security.LockState.Locked, awaitItem().vaultLockState)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun excludedAppHidden_emptiesClipsTabWhileKeepingOtherTabsAccessible() {
        runTest(testDispatcher) {
        repository.saveClip("Normal clip", ClipSource.MANUAL)
        val fakeCapturePrefs = FakeCapturePreferences()
        fakeCapturePrefs.addExcludedPackage("com.phonepe.app")
        fakeCapturePrefs.setHideClipsInExcludedApps(true)

        val vm = KeyboardViewModel(
            clipRepository = repository,
            keyboardPreferences = fakeKeyboardPreferences,
            keyboardStateHolder = stateHolder,
            timeProvider = timeProvider,
            capturePreferences = fakeCapturePrefs,
        )

        vm.onKeyboardVisibilityChanged(true)
        stateHolder.updateContext(KeyboardInputContext(sourcePackage = "com.phonepe.app"))

        vm.uiState.test {
            testScheduler.advanceUntilIdle()
            val hiddenState = expectMostRecentItem()
            assertTrue(hiddenState.isExcludedAppHidden)
            assertTrue(hiddenState.clips.isEmpty())

            fakeCapturePrefs.setHideClipsInExcludedApps(false)
            testScheduler.advanceUntilIdle()
            val visibleState = expectMostRecentItem()
            assertFalse(visibleState.isExcludedAppHidden)
            assertEquals(1, visibleState.clips.size)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }
}

