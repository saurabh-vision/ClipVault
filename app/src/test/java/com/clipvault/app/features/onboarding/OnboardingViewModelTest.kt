package com.clipvault.app.features.onboarding

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.data.local.FakeOnboardingPreferences
import com.clipvault.app.features.keyboard.FakeKeyboardStatusChecker
import com.clipvault.app.features.keyboard.KeyboardStatusObserver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeChecker: FakeKeyboardStatusChecker
    private lateinit var observer: KeyboardStatusObserver
    private lateinit var fakePreferences: FakeOnboardingPreferences
    private lateinit var savedStateHandle: SavedStateHandle

    @Before
    fun setUp() {
        fakeChecker = FakeKeyboardStatusChecker(enabled = false, selected = false)
        observer = KeyboardStatusObserver(fakeChecker)
        fakePreferences = FakeOnboardingPreferences()
        savedStateHandle = SavedStateHandle()
    }

    private fun createViewModel(): OnboardingViewModel {
        return OnboardingViewModel(
            keyboardStatusChecker = fakeChecker,
            keyboardStatusObserver = observer,
            onboardingPreferences = fakePreferences,
            savedStateHandle = savedStateHandle,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun initialState_startsOnPage0WithUncheckedKeyboard() {
        runTest {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val state = awaitItem()
            assertEquals(OnboardingUiState.PAGE_WELCOME, state.currentPage)
            assertFalse(state.isKeyboardEnabled)
            assertFalse(state.isKeyboardSelected)
            assertFalse(state.isBothDone)
            assertFalse(state.isReplay)
        }
    }
    }

    @Test
    fun pageNavigation_advancesAndDecrementsCorrectly() {
        runTest {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            assertEquals(0, initial.currentPage)
            val maxPage = initial.totalSteps - 1

            for (expected in 1..maxPage) {
                viewModel.nextPage()
                assertEquals(expected, awaitItem().currentPage)
            }

            // Clamps at max page
            viewModel.nextPage()
            expectNoEvents()

            for (expected in (maxPage - 1) downTo 0) {
                viewModel.previousPage()
                assertEquals(expected, awaitItem().currentPage)
            }

            // Clamps at min page
            viewModel.previousPage()
            expectNoEvents()
        }
    }
    }

    @Test
    fun savedStateHandle_restoresCurrentPageAcrossProcessDeath() {
        runTest {
        // Pre-populate saved state handle as if restored from process death on Page 2
        savedStateHandle[OnboardingViewModel.KEY_CURRENT_PAGE] = OnboardingUiState.PAGE_ALL_SET
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val state = awaitItem()
            assertEquals(OnboardingUiState.PAGE_ALL_SET, state.currentPage)
        }
    }
    }

    @Test
    fun polling_startsAndUpdatesStatusWhenUserEnablesKeyboard() {
        runTest {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            val initial = awaitItem()
            assertFalse(initial.isKeyboardEnabled)

            viewModel.startPolling(pollIntervalMillis = 200L)

            // User enables keyboard in settings
            fakeChecker.enabled = true
            testScheduler.advanceTimeBy(200L)

            val enabledState = awaitItem()
            assertTrue(enabledState.isKeyboardEnabled)
            assertFalse(enabledState.isKeyboardSelected)

            // User selects keyboard as default
            fakeChecker.selected = true
            testScheduler.advanceTimeBy(200L)

            val bothDoneState = awaitItem()
            assertTrue(bothDoneState.isKeyboardEnabled)
            assertTrue(bothDoneState.isKeyboardSelected)
            assertTrue(bothDoneState.isBothDone)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun skipOnboarding_setsCompletedInPreferencesAndInvokesCallback() {
        runTest {
        val viewModel = createViewModel()
        var callbackInvoked = false

        viewModel.skipOnboarding {
            callbackInvoked = true
        }
        testScheduler.advanceUntilIdle()

        assertTrue("Callback should be invoked", callbackInvoked)
        val prefState = fakePreferences.onboardingStateFlow.first()
        assertTrue("Onboarding should be marked completed", prefState.completed)
    }
    }

    @Test
    fun finishOnboarding_setsCompletedInPreferencesAndInvokesCallback() {
        runTest {
        val viewModel = createViewModel()
        var callbackInvoked = false

        viewModel.finishOnboarding {
            callbackInvoked = true
        }
        testScheduler.advanceUntilIdle()

        assertTrue("Callback should be invoked", callbackInvoked)
        val prefState = fakePreferences.onboardingStateFlow.first()
        assertTrue("Onboarding should be marked completed", prefState.completed)
    }
    }

    @Test
    fun replayMode_doesNotResetOrMutateCompletedPreference() {
        runTest {
        fakePreferences.setOnboardingCompleted(true)
        val viewModel = createViewModel()
        viewModel.initReplay(isReplay = true)

        var finished = false
        viewModel.finishOnboarding {
            finished = true
        }
        testScheduler.advanceUntilIdle()

        assertTrue(finished)
        val prefState = fakePreferences.onboardingStateFlow.first()
        assertTrue("Completed flag remains true", prefState.completed)
    }
    }

    @Test
    fun systemActions_delegateToKeyboardStatusChecker() {
        val viewModel = createViewModel()

        viewModel.createInputMethodSettingsIntent()
        assertTrue(fakeChecker.settingsIntentCreated)

        viewModel.showInputMethodPicker()
        assertTrue(fakeChecker.pickerShown)
    }
}

