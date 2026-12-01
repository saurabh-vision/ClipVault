package com.clipvault.app.features.clips

import com.clipvault.app.data.local.TrashRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashRetentionFormatterTest {

    private val dayMillis = 86_400_000L

    @Test
    fun computeStatus_returnsNever_whenRetentionIsNever() {
        val deletedAt = 1_000_000L
        val now = 5_000_000L
        val status = TrashRetentionFormatter.computeStatus(deletedAt, TrashRetention.NEVER, now)
        assertEquals(TrashExpiryStatus.Never, status)
    }

    @Test
    fun computeStatus_returnsOverdue_whenBeyondRetentionWindow() {
        val deletedAt = 1_000_000L
        val retention = TrashRetention.DAYS_7
        val now = deletedAt + (7 * dayMillis) + 1000L // 1 sec overdue
        val status = TrashRetentionFormatter.computeStatus(deletedAt, retention, now)
        assertEquals(TrashExpiryStatus.Overdue, status)
    }

    @Test
    fun computeStatus_returnsToday_whenLessThanOneDayLeft() {
        val deletedAt = 1_000_000L
        val retention = TrashRetention.DAYS_7
        // Expiry is at 1_000_000 + 7 days
        // Now is 12 hours before expiry
        val now = deletedAt + (7 * dayMillis) - (12 * 3_600_000L)
        val status = TrashRetentionFormatter.computeStatus(deletedAt, retention, now)
        assertEquals(TrashExpiryStatus.Today, status)
    }

    @Test
    fun computeStatus_returnsDaysLeft_roundsUpCorrectly() {
        val deletedAt = 1_000_000L
        val retention = TrashRetention.DAYS_30

        // Exactly 5 days remaining
        val now5Days = deletedAt + (30 * dayMillis) - (5 * dayMillis)
        val status5 = TrashRetentionFormatter.computeStatus(deletedAt, retention, now5Days)
        assertTrue(status5 is TrashExpiryStatus.DaysLeft)
        assertEquals(5, (status5 as TrashExpiryStatus.DaysLeft).days)

        // 4.2 days remaining -> rounds up to 5 days
        val now4Point2 = deletedAt + (30 * dayMillis) - (4 * dayMillis + 4 * 3_600_000L)
        val statusFraction = TrashRetentionFormatter.computeStatus(deletedAt, retention, now4Point2)
        assertTrue(statusFraction is TrashExpiryStatus.DaysLeft)
        assertEquals(5, (statusFraction as TrashExpiryStatus.DaysLeft).days)
    }
}

