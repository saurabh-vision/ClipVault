package com.clipvault.app.core.util

/**
 * Controllable [TimeProvider] for deterministic unit testing.
 */
class FakeTimeProvider(
    private var currentTimeMillis: Long = 1_000_000L,
    private var currentElapsedRealtime: Long = 10_000L,
) : TimeProvider {
    override fun nowMillis(): Long = currentTimeMillis
    override fun elapsedRealtime(): Long = currentElapsedRealtime

    fun setTime(millis: Long) {
        currentTimeMillis = millis
    }

    fun setElapsedRealtime(millis: Long) {
        currentElapsedRealtime = millis
    }

    fun advanceTimeBy(millis: Long) {
        currentTimeMillis += millis
        currentElapsedRealtime += millis
    }
}

