package com.clipvault.app.features.tools

import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeUtilsTest {

    private fun clip(
        id: Long,
        content: String,
        createdAt: Long = id * 1000L,
        isSensitive: Boolean = false,
        deletedAt: Long? = null,
    ): Clip = Clip(
        id = id,
        content = content,
        source = ClipSource.MANUAL,
        isSensitive = isSensitive,
        createdAt = createdAt,
        updatedAt = createdAt,
        deletedAt = deletedAt,
    )

    @Test
    fun mergeClips_respectsOrderSeparatorTrimDedupeAndSensitiveSkipping() {
        val clips = listOf(
            clip(1, "  beta  ", createdAt = 200L),
            clip(2, "secret-token", createdAt = 300L, isSensitive = true),
            clip(3, "alpha", createdAt = 100L),
            clip(4, "  beta  ", createdAt = 400L),
        )

        val result = MergeUtils.mergeClips(
            clips = clips,
            config = MergeConfig(
                order = MergeOrder.CHRONOLOGICAL_OLDEST_FIRST,
                separator = MergeSeparator.COMMA_SPACE,
                trimEach = true,
                removeDuplicates = true,
            ),
        )

        assertEquals("alpha, beta", result.text)
        assertEquals(2, result.mergedCount)
        assertEquals(1, result.skippedSensitiveCount)
        assertEquals(1, result.droppedDuplicateCount)
    }

    @Test
    fun mergeClips_truncatesCustomSeparatorAndEnforcesCountAndCharLimits() {
        val customSepResult = MergeUtils.mergeClips(
            clips = listOf(clip(1, "a"), clip(2, "b")),
            config = MergeConfig(
                separator = MergeSeparator.CUSTOM,
                customSeparator = "1234567890EXTRA",
            ),
        )
        assertEquals("a1234567890b", customSepResult.text)

        val overCount = (1..205).map { clip(it.toLong(), "x") }
        val countRes = MergeUtils.mergeClips(overCount)
        assertEquals(ToolsConstants.MAX_MERGE_CLIPS, countRes.mergedCount)
        assertTrue(countRes.truncatedByCountLimit)

        val bigClip = "a".repeat(60_000)
        val charRes = MergeUtils.mergeClips(listOf(clip(1, bigClip), clip(2, bigClip)))
        assertEquals(1, charRes.mergedCount)
        assertTrue(charRes.truncatedByCharLimit)
    }
}

