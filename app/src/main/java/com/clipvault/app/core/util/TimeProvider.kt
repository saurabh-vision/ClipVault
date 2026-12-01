package com.clipvault.app.core.util

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for epoch time and monotonic elapsed time access to enable deterministic testing.
 */
interface TimeProvider {
    fun nowMillis(): Long
    fun elapsedRealtime(): Long
}

/**
 * Production implementation backed by the system clock and monotonic timer.
 */
@Singleton
class SystemTimeProvider @Inject constructor() : TimeProvider {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
}

