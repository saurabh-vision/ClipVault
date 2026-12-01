package com.clipvault.app.features.keyboard

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackspaceRepeatHelperTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Test
    fun backspaceRepeat_firesImmediatelyOnce() = testScope.runTest {
        var deleteCount = 0
        val helper = BackspaceRepeatHelper(
            scope = this,
            dispatcher = testDispatcher,
            initialDelayMillis = 400L,
            repeatIntervalMillis = 50L,
        )

        helper.start { deleteCount++ }

        assertEquals(1, deleteCount)
        assertTrue(helper.isRunning)

        helper.stop()
        assertFalse(helper.isRunning)
    }

    @Test
    fun backspaceRepeat_repeatsAfterInitialDelayAndIntervals() = testScope.runTest {
        var deleteCount = 0
        val helper = BackspaceRepeatHelper(
            scope = this,
            dispatcher = testDispatcher,
            initialDelayMillis = 400L,
            repeatIntervalMillis = 50L,
        )

        helper.start { deleteCount++ }
        assertEquals(1, deleteCount)

        testScheduler.advanceTimeBy(399L)
        testScheduler.runCurrent()
        assertEquals(1, deleteCount)

        testScheduler.advanceTimeBy(1L)
        testScheduler.runCurrent()
        assertEquals(2, deleteCount)

        testScheduler.advanceTimeBy(50L)
        testScheduler.runCurrent()
        assertEquals(3, deleteCount)

        testScheduler.advanceTimeBy(100L)
        testScheduler.runCurrent()
        assertEquals(5, deleteCount)

        helper.stop()

        testScheduler.advanceTimeBy(200L)
        testScheduler.runCurrent()
        assertEquals(5, deleteCount)
        assertFalse(helper.isRunning)
    }

    @Test
    fun backspaceRepeat_stopsCleanly() = testScope.runTest {
        var deleteCount = 0
        val helper = BackspaceRepeatHelper(
            scope = this,
            dispatcher = testDispatcher,
            initialDelayMillis = 400L,
            repeatIntervalMillis = 50L,
        )

        helper.start { deleteCount++ }
        assertEquals(1, deleteCount)

        helper.stop()
        testScheduler.advanceTimeBy(1000L)
        testScheduler.runCurrent()
        assertEquals(1, deleteCount)
        assertFalse(helper.isRunning)
    }
}

