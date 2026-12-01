package com.clipvault.app.features.keyboard

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyboardStatusObserverTest {

    private lateinit var fakeChecker: FakeKeyboardStatusChecker
    private lateinit var observer: KeyboardStatusObserver

    @Before
    fun setUp() {
        fakeChecker = FakeKeyboardStatusChecker(enabled = false, selected = false)
        observer = KeyboardStatusObserver(fakeChecker)
    }

    @Test
    fun observeStatus_emitsInitialStateImmediately() {
        runTest {
        observer.observeStatus(pollIntervalMillis = 1000L).test {
            val initial = awaitItem()
            assertFalse(initial.isEnabled)
            assertFalse(initial.isSelected)
            assertFalse(initial.isBothDone)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun observeStatus_pollsAndEmitsUpdatedState() {
        runTest {
        observer.observeStatus(pollIntervalMillis = 500L).test {
            val first = awaitItem()
            assertFalse(first.isEnabled)

            // Step 1: User enables keyboard
            fakeChecker.enabled = true
            testScheduler.advanceTimeBy(500L)

            val second = awaitItem()
            assertTrue(second.isEnabled)
            assertFalse(second.isSelected)
            assertFalse(second.isBothDone)

            // Step 2: User selects keyboard (both done)
            fakeChecker.selected = true
            testScheduler.advanceTimeBy(500L)

            val third = awaitItem()
            assertTrue(third.isEnabled)
            assertTrue(third.isSelected)
            assertTrue(third.isBothDone)

            // Auto-stop when both done
            awaitComplete()
        }
    }
    }

    @Test
    fun observeStatus_stopsAutomaticallyWhenInitiallyBothDone() {
        runTest {
        fakeChecker.enabled = true
        fakeChecker.selected = true

        observer.observeStatus(pollIntervalMillis = 1000L).test {
            val state = awaitItem()
            assertTrue(state.isBothDone)
            awaitComplete()
        }
    }
    }
}

