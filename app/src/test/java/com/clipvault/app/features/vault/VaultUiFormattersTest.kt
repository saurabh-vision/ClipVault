package com.clipvault.app.features.vault

import com.clipvault.app.data.local.TrashRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class VaultUiFormattersTest {

    private val fixedZone = ZoneId.of("UTC")

    @Test
    fun formatTimestamp_zeroOrNegative_returnsEmpty() {
        assertEquals("", VaultUiFormatters.formatTimestamp(0L, fixedZone))
        assertEquals("", VaultUiFormatters.formatTimestamp(-100L, fixedZone))
    }

    @Test
    fun formatTimestamp_validTimestamp_returnsFormatted() {
        // 2026-05-15 10:30 UTC = 1778841000000L
        val timestamp = 1778841000000L
        val formatted = VaultUiFormatters.formatTimestamp(timestamp, fixedZone)
        assertEquals("May 15, 2026 10:30 AM", formatted)
    }

    @Test
    fun calculateDaysRemaining_retentionNever_returnsNull() {
        val result = VaultUiFormatters.calculateDaysRemaining(
            trashedAtMillis = 1000L,
            retention = TrashRetention.NEVER,
            nowMillis = 2000L,
        )
        assertNull(result)
    }

    @Test
    fun calculateDaysRemaining_days30_calculatesRemaining() {
        val now = 100_000_000_000L
        val oneDayMillis = 86_400_000L

        // Trashed 5 days ago with 30-day retention -> 25 days left
        val trashedAt = now - (5 * oneDayMillis)
        val remaining = VaultUiFormatters.calculateDaysRemaining(
            trashedAtMillis = trashedAt,
            retention = TrashRetention.DAYS_30,
            nowMillis = now,
        )
        assertEquals(25, remaining)
    }

    @Test
    fun calculateDaysRemaining_pastExpiry_coercesToOne() {
        val now = 100_000_000_000L
        val oneDayMillis = 86_400_000L

        // Trashed 40 days ago with 30-day retention -> coerced to 1 day minimum
        val trashedAt = now - (40 * oneDayMillis)
        val remaining = VaultUiFormatters.calculateDaysRemaining(
            trashedAtMillis = trashedAt,
            retention = TrashRetention.DAYS_30,
            nowMillis = now,
        )
        assertEquals(1, remaining)
    }
}

