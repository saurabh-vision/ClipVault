package com.clipvault.app.features.scan

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrDecoderTest {

    @Test
    fun throttle_rateLimitsScans_respectsMinInterval() {
        val throttle = QrLiveThrottle(minIntervalMs = 200L, debounceSameMs = 1200L)

        // First scan at t=0
        assertTrue(throttle.shouldScan(0L))
        throttle.markScanned(0L)

        // Too soon at t=100
        assertFalse(throttle.shouldScan(100L))

        // Allowed at t=200
        assertTrue(throttle.shouldScan(200L))
        throttle.markScanned(200L)
    }

    @Test
    fun throttle_debouncesDuplicateContent() {
        val throttle = QrLiveThrottle(minIntervalMs = 200L, debounceSameMs = 1200L)

        // First detection of "https://example.com" at t=100
        assertTrue(throttle.shouldAcceptResult("https://example.com", 100L))

        // Same content within 1200ms debounce window should be rejected
        assertFalse(throttle.shouldAcceptResult("https://example.com", 500L))
        assertFalse(throttle.shouldAcceptResult("https://example.com", 1299L))

        // Same content after 1200ms elapsed should be accepted
        assertTrue(throttle.shouldAcceptResult("https://example.com", 1301L))
    }

    @Test
    fun throttle_acceptsDifferentContentImmediately() {
        val throttle = QrLiveThrottle(minIntervalMs = 200L, debounceSameMs = 1200L)

        assertTrue(throttle.shouldAcceptResult("contentA", 100L))
        assertTrue(throttle.shouldAcceptResult("contentB", 200L))
    }

    @Test
    fun throttle_resetClearsHistory() {
        val throttle = QrLiveThrottle(minIntervalMs = 200L, debounceSameMs = 1200L)

        assertTrue(throttle.shouldAcceptResult("contentA", 100L))
        throttle.reset()

        // After reset, same content is accepted again without waiting for debounce timeout
        assertTrue(throttle.shouldAcceptResult("contentA", 150L))
    }
}

