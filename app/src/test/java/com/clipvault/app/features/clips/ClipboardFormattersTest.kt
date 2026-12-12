package com.clipvault.app.features.clips

import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class ClipboardFormattersTest {

    private val zoneUtc = ZoneId.of("UTC")
    private val zoneNewYork = ZoneId.of("America/New_York")

    @Test
    fun groupClipsByRecency_emptyList_returnsEmpty() {
        val sections = groupClipsByRecency(
            clips = emptyList(),
            filter = ClipFilter.ALL,
            nowMillis = 1_000_000L,
            zoneId = zoneUtc,
        )
        assertTrue(sections.isEmpty())
    }

    @Test
    fun groupClipsByRecency_pinnedClips_appearInPinnedSectionOnlyOnAllFilter() {
        val now = ZonedDateTime.of(2026, 11, 4, 12, 0, 0, 0, zoneUtc).toInstant().toEpochMilli()

        val pinnedClip = createTestClip(id = 1, isPinned = true, updatedAt = now)
        val regularClip = createTestClip(id = 2, isPinned = false, updatedAt = now)

        // On ALL filter: pinned section is separated
        val allSections = groupClipsByRecency(
            clips = listOf(pinnedClip, regularClip),
            filter = ClipFilter.ALL,
            nowMillis = now,
            zoneId = zoneUtc,
        )

        assertEquals(2, allSections.size)
        assertEquals(ClipSectionType.PINNED, allSections[0].type)
        assertEquals(listOf(pinnedClip), allSections[0].clips)
        assertEquals(ClipSectionType.TODAY, allSections[1].type)
        assertEquals(listOf(regularClip), allSections[1].clips)

        // On FAVORITES filter: pinned clip is grouped by date (not separate pinned section)
        val favSections = groupClipsByRecency(
            clips = listOf(pinnedClip, regularClip),
            filter = ClipFilter.FAVORITES,
            nowMillis = now,
            zoneId = zoneUtc,
        )

        assertEquals(1, favSections.size)
        assertEquals(ClipSectionType.TODAY, favSections[0].type)
        assertEquals(listOf(pinnedClip, regularClip), favSections[0].clips)
    }

    @Test
    fun groupClipsByRecency_midnightBoundary_correctlyDistinguishesTodayAndYesterday() {
        // Now is 2026-11-04 00:03:00 UTC (3 mins after midnight)
        val now = ZonedDateTime.of(2026, 11, 4, 0, 3, 0, 0, zoneUtc).toInstant().toEpochMilli()

        // 1 min ago (2026-11-04 00:02:00) -> TODAY
        val clipToday = createTestClip(
            id = 1,
            updatedAt = ZonedDateTime.of(2026, 11, 4, 0, 2, 0, 0, zoneUtc).toInstant().toEpochMilli(),
        )

        // 5 mins ago (2026-11-03 23:58:00) -> YESTERDAY
        val clipYesterday = createTestClip(
            id = 2,
            updatedAt = ZonedDateTime.of(2026, 11, 3, 23, 58, 0, 0, zoneUtc).toInstant().toEpochMilli(),
        )

        // 2 days ago (2026-11-02 15:00:00) -> THIS_WEEK
        val clipThisWeek = createTestClip(
            id = 3,
            updatedAt = ZonedDateTime.of(2026, 11, 2, 15, 0, 0, 0, zoneUtc).toInstant().toEpochMilli(),
        )

        // 8 days ago (2026-10-27 15:00:00) -> EARLIER
        val clipEarlier = createTestClip(
            id = 4,
            updatedAt = ZonedDateTime.of(2026, 10, 27, 15, 0, 0, 0, zoneUtc).toInstant().toEpochMilli(),
        )

        val sections = groupClipsByRecency(
            clips = listOf(clipToday, clipYesterday, clipThisWeek, clipEarlier),
            filter = ClipFilter.ALL,
            nowMillis = now,
            zoneId = zoneUtc,
        )

        assertEquals(4, sections.size)
        assertEquals(ClipSectionType.TODAY, sections[0].type)
        assertEquals(listOf(clipToday), sections[0].clips)

        assertEquals(ClipSectionType.YESTERDAY, sections[1].type)
        assertEquals(listOf(clipYesterday), sections[1].clips)

        assertEquals(ClipSectionType.THIS_WEEK, sections[2].type)
        assertEquals(listOf(clipThisWeek), sections[2].clips)

        assertEquals(ClipSectionType.EARLIER, sections[3].type)
        assertEquals(listOf(clipEarlier), sections[3].clips)
    }

    @Test
    fun groupClipsByRecency_dstTransition_handlesTimezoneOffsetShiftsSafely() {
        // In America/New_York, DST fall-back in Nov 2026 occurs on Sunday Nov 1, 2026.
        val now = ZonedDateTime.of(2026, 11, 2, 10, 0, 0, 0, zoneNewYork).toInstant().toEpochMilli()

        val clipToday = createTestClip(
            id = 1,
            updatedAt = ZonedDateTime.of(2026, 11, 2, 8, 0, 0, 0, zoneNewYork).toInstant().toEpochMilli(),
        )

        val clipYesterday = createTestClip(
            id = 2,
            updatedAt = ZonedDateTime.of(2026, 11, 1, 14, 0, 0, 0, zoneNewYork).toInstant().toEpochMilli(),
        )

        val sections = groupClipsByRecency(
            clips = listOf(clipToday, clipYesterday),
            filter = ClipFilter.ALL,
            nowMillis = now,
            zoneId = zoneNewYork,
        )

        assertEquals(2, sections.size)
        assertEquals(ClipSectionType.TODAY, sections[0].type)
        assertEquals(ClipSectionType.YESTERDAY, sections[1].type)
    }

    @Test
    fun formatRelativeTime_formatsDurationsAndDatesAccurately() {
        val now = ZonedDateTime.of(2026, 11, 4, 15, 30, 0, 0, zoneUtc).toInstant().toEpochMilli()

        // 30 seconds ago
        assertEquals("Just now", formatRelativeTime(now - 30_000L, now, zoneUtc))

        // 15 minutes ago
        assertEquals("15 min ago", formatRelativeTime(now - 15 * 60_000L, now, zoneUtc))

        // 2 hours ago (same calendar day)
        assertEquals("2 hours ago", formatRelativeTime(now - 2 * 3_600_000L, now, zoneUtc))

        // Yesterday
        val yesterdayMillis = ZonedDateTime.of(2026, 11, 3, 15, 0, 0, 0, zoneUtc).toInstant().toEpochMilli()
        assertEquals("Yesterday", formatRelativeTime(yesterdayMillis, now, zoneUtc))

        // Earlier in 2026 (e.g. Oct 12)
        val oct12Millis = ZonedDateTime.of(2026, 10, 12, 10, 0, 0, 0, zoneUtc).toInstant().toEpochMilli()
        assertEquals("Oct 12", formatRelativeTime(oct12Millis, now, zoneUtc))

        // Previous year (e.g. Oct 12, 2025)
        val prevYearMillis = ZonedDateTime.of(2025, 10, 12, 10, 0, 0, 0, zoneUtc).toInstant().toEpochMilli()
        assertEquals("Oct 12, 2025", formatRelativeTime(prevYearMillis, now, zoneUtc))
    }

    @Test
    fun groupClipsByRecency_largeList_executesWithinBudget() {
        val now = System.currentTimeMillis()
        val clips = (1..5_000).map { i ->
            createTestClip(
                id = i.toLong(),
                isPinned = i <= 10,
                updatedAt = now - (i * 300_000L),
            )
        }

        val startTime = System.nanoTime()
        val sections = groupClipsByRecency(
            clips = clips,
            filter = ClipFilter.ALL,
            nowMillis = now,
            zoneId = zoneUtc,
        )
        val elapsedMs = (System.nanoTime() - startTime) / 1_000_000

        assertEquals(5, sections.size)
        // Grouping 5,000 items should take well under 500ms even under heavy CPU load
        assertTrue("Expected < 500ms, took $elapsedMs ms", elapsedMs < 500)
    }

    private fun createTestClip(
        id: Long,
        isPinned: Boolean = false,
        updatedAt: Long,
    ): Clip = Clip(
        id = id,
        content = "Clip $id content",
        type = ClipType.TEXT,
        source = ClipSource.MANUAL,
        isPinned = isPinned,
        createdAt = updatedAt,
        updatedAt = updatedAt,
    )
}

