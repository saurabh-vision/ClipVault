package com.clipvault.app.features.stats

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsCountersTest {

    @Test
    fun defaultMonthlyStats_areAllZero() {
        val stats = MonthlyStats()
        assertEquals(0L, stats.captured)
        assertEquals(0L, stats.merged)
        assertEquals(0L, stats.expiredDeleted)
        assertEquals(0L, stats.clipboardAutoCleared)
        assertEquals(0L, stats.sensitiveBlocked)
        assertEquals(0L, stats.shared)
    }

    @Test
    fun increment_updatesTargetCounter() {
        runTest {
        val counters = FakeStatsCounters()

        counters.increment(StatsCounterType.CAPTURED, 5)
        counters.increment(StatsCounterType.MERGED, 2)
        counters.increment(StatsCounterType.EXPIRED_DELETED, 1)

        val stats = counters.monthlyStatsFlow.first()["2026-11"] ?: MonthlyStats()
        assertEquals(5L, stats.captured)
        assertEquals(2L, stats.merged)
        assertEquals(1L, stats.expiredDeleted)
        assertEquals(0L, stats.clipboardAutoCleared)
    }
    }

    @Test
    fun disabledCounters_ignoresIncrements() {
        runTest {
        val counters = FakeStatsCounters(initialKeepCounters = false)

        counters.increment(StatsCounterType.CAPTURED, 10)

        val map = counters.monthlyStatsFlow.first()
        assertTrue("Disabled counters should not create or update map", map.isEmpty())
    }
    }

    @Test
    fun clearAllStats_resetsMap() {
        runTest {
        val counters = FakeStatsCounters()
        counters.increment(StatsCounterType.CAPTURED, 10)

        assertFalse(counters.monthlyStatsFlow.first().isEmpty())

        counters.clearAllStats()

        assertTrue(counters.monthlyStatsFlow.first().isEmpty())
    }
    }

    @Test
    fun toggleKeepUsageCounters_updatesFlow() {
        runTest {
        val counters = FakeStatsCounters(initialKeepCounters = true)
        assertTrue(counters.keepUsageCountersFlow.first())

        counters.setKeepUsageCounters(false)
        assertFalse(counters.keepUsageCountersFlow.first())
    }
    }

    @Test
    fun monthRollover_isolatesMonthlyBuckets() {
        runTest {
        val counters = FakeStatsCounters()
        counters.activeMonthKey = "2026-10"
        counters.increment(StatsCounterType.CAPTURED, 15)

        counters.activeMonthKey = "2026-11"
        counters.increment(StatsCounterType.CAPTURED, 25)

        val map = counters.monthlyStatsFlow.first()
        assertEquals(15L, map["2026-10"]?.captured)
        assertEquals(25L, map["2026-11"]?.captured)
    }
    }
}

