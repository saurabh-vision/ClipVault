package com.clipvault.app.features.clips

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DateFilterTest {

    private val zoneId = ZoneId.of("UTC")

    @Test
    fun resolveDateFilterMinMillis_any_returnsNull() {
        val result = resolveDateFilterMinMillis(DateFilter.ANY, 1_000_000_000L, zoneId)
        assertNull(result)
    }

    @Test
    fun resolveDateFilterMinMillis_today_returnsStartOfDay() {
        // 2026-03-15 14:30:00 UTC
        val fixedInstant = Instant.parse("2026-03-15T14:30:00Z")
        val nowMillis = fixedInstant.toEpochMilli()

        val result = resolveDateFilterMinMillis(DateFilter.TODAY, nowMillis, zoneId)
        assertNotNull(result)

        val resultInstant = Instant.ofEpochMilli(result!!)
        assertEquals("2026-03-15T00:00:00Z", resultInstant.toString())
    }

    @Test
    fun resolveDateFilterMinMillis_last7Days_returns7DaysAgo() {
        val nowMillis = 1_000_000_000L
        val result = resolveDateFilterMinMillis(DateFilter.LAST_7_DAYS, nowMillis, zoneId)
        assertNotNull(result)
        val expected = nowMillis - (7L * 86_400_000L)
        assertEquals(expected, result)
    }

    @Test
    fun resolveDateFilterMinMillis_last30Days_returns30DaysAgo() {
        val nowMillis = 1_000_000_000L
        val result = resolveDateFilterMinMillis(DateFilter.LAST_30_DAYS, nowMillis, zoneId)
        assertNotNull(result)
        val expected = nowMillis - (30L * 86_400_000L)
        assertEquals(expected, result)
    }
}

