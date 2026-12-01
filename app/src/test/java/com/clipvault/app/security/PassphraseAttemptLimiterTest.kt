package com.clipvault.app.security

import com.clipvault.app.core.util.FakeTimeProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PassphraseAttemptLimiterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var limiter: PassphraseAttemptLimiter

    @Before
    fun setUp() {
        timeProvider = FakeTimeProvider(currentTimeMillis = 1_000_000L)
        limiter = PassphraseAttemptLimiter(storageDir = tempFolder.root, timeProvider = timeProvider)
    }

    @Test
    fun initial_isNotThrottled() {
        assertFalse(limiter.isThrottled())
        assertEquals(0L, limiter.getRemainingThrottleMillis())
    }

    @Test
    fun failures_escalateAccordingToSchedule() {
        // Attempt 1: failure -> 0 delay
        limiter.recordFailure()
        assertFalse(limiter.isThrottled())
        assertEquals(0L, limiter.getRemainingThrottleMillis())

        // Attempt 2: failure -> 0 delay
        limiter.recordFailure()
        assertFalse(limiter.isThrottled())
        assertEquals(0L, limiter.getRemainingThrottleMillis())

        // Attempt 3: failure -> 5 second delay
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())
        assertEquals(5_000L, limiter.getRemainingThrottleMillis())

        // Fast forward 3 seconds: 2 seconds remaining
        timeProvider.advanceTimeBy(3_000L)
        assertTrue(limiter.isThrottled())
        assertEquals(2_000L, limiter.getRemainingThrottleMillis())

        // Fast forward 2 seconds: cooldown elapsed
        timeProvider.advanceTimeBy(2_000L)
        assertFalse(limiter.isThrottled())
        assertEquals(0L, limiter.getRemainingThrottleMillis())

        // Attempt 4: failure -> 30 second delay
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())
        assertEquals(30_000L, limiter.getRemainingThrottleMillis())

        // Attempt 5: failure -> 60 second delay
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())
        assertEquals(60_000L, limiter.getRemainingThrottleMillis())

        // Attempt 6: failure -> 300 second (5 min) delay
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())
        assertEquals(300_000L, limiter.getRemainingThrottleMillis())

        // Attempt 7: failure -> 900 second (15 min) delay
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())
        assertEquals(900_000L, limiter.getRemainingThrottleMillis())

        // Attempt 8: failure -> 3,600 second (1 hour) delay (cap)
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())
        assertEquals(3_600_000L, limiter.getRemainingThrottleMillis())

        // Attempt 9: capped at 1 hour
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())
        assertEquals(3_600_000L, limiter.getRemainingThrottleMillis())
    }

    @Test
    fun recordSuccess_clearsThrottle() {
        limiter.recordFailure()
        limiter.recordFailure()
        limiter.recordFailure()
        assertTrue(limiter.isThrottled())

        limiter.recordSuccess()
        assertFalse(limiter.isThrottled())
        assertEquals(0L, limiter.getRemainingThrottleMillis())
    }

    @Test
    fun persistence_reloadsStateFromDisk() {
        limiter.recordFailure()
        limiter.recordFailure()
        limiter.recordFailure()
        limiter.recordFailure() // 4 failures -> 30s delay

        // Create new limiter instance pointing to same directory
        val newLimiter = PassphraseAttemptLimiter(storageDir = tempFolder.root, timeProvider = timeProvider)
        assertTrue(newLimiter.isThrottled())
        assertEquals(30_000L, newLimiter.getRemainingThrottleMillis())
    }
}

