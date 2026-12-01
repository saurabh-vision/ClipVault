package com.clipvault.app.features.quickaccess

import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDataTest {

    @Suppress("LongParameterList")
    private fun createClip(
        id: Long,
        text: String = "Test clip $id",
        isPinned: Boolean = false,
        isFavorite: Boolean = false,
        isSensitive: Boolean = false,
        type: ClipType = ClipType.TEXT,
        isTrashed: Boolean = false,
        expiresAt: Long? = null,
        createdAt: Long = id * 1000L,
    ): Clip {
        return Clip(
            id = id,
            content = text,
            type = type,
            isPinned = isPinned,
            isFavorite = isFavorite,
            isSensitive = isSensitive,
            deletedAt = if (isTrashed) 100L else null,
            expiresAt = expiresAt,
            createdAt = createdAt,
            updatedAt = createdAt,
            source = ClipSource.KEYBOARD,
        )
    }

    @Test
    fun filterAndRank_excludesSensitiveAndOtpClips() {
        val clips = listOf(
            createClip(id = 1, text = "Normal clip"),
            createClip(id = 2, text = "Sensitive clip", isSensitive = true),
            createClip(id = 3, text = "123456", type = ClipType.OTP),
            createClip(id = 4, text = "Trashed clip", isTrashed = true),
            createClip(id = 5, text = "Expired clip", expiresAt = 500L),
        )

        val result = WidgetData.filterAndRankClips(clips, nowMillis = 1000L)
        assertEquals(1, result.size)
        assertEquals(1L, result[0].id)
    }

    @Test
    fun filterAndRank_ranksPinnedFirstThenFavoritesThenRecents() {
        val clips = listOf(
            createClip(id = 1, text = "Recent 1", createdAt = 1000L),
            createClip(id = 2, text = "Pinned old", isPinned = true, createdAt = 500L),
            createClip(id = 3, text = "Favorite medium", isFavorite = true, createdAt = 800L),
            createClip(id = 4, text = "Pinned newest", isPinned = true, createdAt = 1200L),
        )

        val result = WidgetData.filterAndRankClips(clips, limit = 5, includeFavorites = true)
        assertEquals(4, result.size)
        // Pinned newest (id 4), then Pinned old (id 2)
        assertEquals(4L, result[0].id)
        assertEquals(2L, result[1].id)
        // Then favorite (id 3)
        assertEquals(3L, result[2].id)
        // Then remaining recent (id 1)
        assertEquals(1L, result[3].id)
    }

    @Test
    fun filterAndRank_enforcesLimit() {
        val clips = (1L..20L).map { createClip(id = it) }
        val result = WidgetData.filterAndRankClips(clips, limit = 5)
        assertEquals(5, result.size)
    }

    @Test
    fun formatWidgetPreview_respectsShowTextSetting() {
        val clip = createClip(id = 1, text = "Sensitive secret words", type = ClipType.URL)

        val previewShown = WidgetData.formatWidgetPreview(clip, showText = true)
        assertTrue(previewShown.contains("Sensitive secret words"))

        val previewHidden = WidgetData.formatWidgetPreview(clip, showText = false)
        assertEquals("[URL]", previewHidden)
        assertFalse(previewHidden.contains("Sensitive"))
    }
}

