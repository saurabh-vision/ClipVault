package com.clipvault.app.features.keyboard

import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartOrderingTest {

    private val baseNow = 1_000_000_000L
    private val minuteMillis = 60_000L

    @Suppress("LongParameterList")
    private fun createClip(
        id: Long,
        content: String = "Clip $id",
        type: ClipType = ClipType.TEXT,
        isPinned: Boolean = false,
        isFavorite: Boolean = false,
        isSensitive: Boolean = false,
        updatedAt: Long = baseNow,
        expiresAt: Long? = null,
        deletedAt: Long? = null,
    ): Clip = Clip(
        id = id,
        content = content,
        type = type,
        source = ClipSource.MANUAL,
        sourcePackage = null,
        isPinned = isPinned,
        isFavorite = isFavorite,
        isSensitive = isSensitive,
        copyCount = 1,
        folderId = null,
        createdAt = updatedAt,
        updatedAt = updatedAt,
        lastUsedAt = null,
        expiresAt = expiresAt,
        deletedAt = deletedAt,
    )

    @Test
    fun rankClips_emptyList_returnsEmpty() {
        val result = SmartOrdering.rankClipsForContext(
            clips = emptyList(),
            context = KeyboardInputContext(),
            now = baseNow,
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun rankClips_excludesExpiredAndTrashed() {
        val clips = listOf(
            createClip(id = 1, content = "Active", updatedAt = baseNow),
            createClip(id = 2, content = "Expired", expiresAt = baseNow - 1000L),
            createClip(id = 3, content = "Trashed", deletedAt = baseNow - 5000L),
        )

        val result = SmartOrdering.rankClipsForContext(clips, KeyboardInputContext(), baseNow)
        assertEquals(1, result.size)
        assertEquals(1L, result[0].id)
    }

    @Test
    fun rankClips_otpField_prioritizesRecentOtps() {
        val context = KeyboardInputContext(looksLikeOtpField = true)
        val clips = listOf(
            createClip(
                id = 1,
                content = "Pinned Note",
                type = ClipType.TEXT,
                isPinned = true,
                updatedAt = baseNow,
            ),
            createClip(
                id = 2,
                content = "Recent OTP 5m",
                type = ClipType.OTP,
                updatedAt = baseNow - (5 * minuteMillis),
            ),
            createClip(
                id = 3,
                content = "Old OTP 15m",
                type = ClipType.OTP,
                updatedAt = baseNow - (15 * minuteMillis),
            ),
        )

        val result = SmartOrdering.rankClipsForContext(clips, context, baseNow)

        assertEquals(2L, result[0].id)
        assertEquals(1L, result[1].id)
        assertEquals(3L, result[2].id)
    }

    @Test
    fun rankClips_emailField_prioritizesEmailClips() {
        val context = KeyboardInputContext(isEmailField = true)
        val clips = listOf(
            createClip(id = 1, content = "Pinned Phone", type = ClipType.PHONE, isPinned = true, updatedAt = baseNow),
            createClip(id = 2, content = "user@example.com", type = ClipType.EMAIL, updatedAt = baseNow - 1000L),
            createClip(id = 3, content = "Recent Note", type = ClipType.TEXT, updatedAt = baseNow),
        )

        val result = SmartOrdering.rankClipsForContext(clips, context, baseNow)
        assertEquals(2L, result[0].id)
        assertEquals(1L, result[1].id)
        assertEquals(3L, result[2].id)
    }

    @Test
    fun rankClips_uriField_prioritizesUrlClips() {
        val context = KeyboardInputContext(isUriField = true)
        val clips = listOf(
            createClip(id = 1, content = "Pinned Phone", type = ClipType.PHONE, isPinned = true, updatedAt = baseNow),
            createClip(id = 2, content = "https://clipvault.app", type = ClipType.URL, updatedAt = baseNow - 1000L),
        )

        val result = SmartOrdering.rankClipsForContext(clips, context, baseNow)
        assertEquals(2L, result[0].id)
        assertEquals(1L, result[1].id)
    }

    @Test
    fun rankClips_phoneField_prioritizesPhoneClips() {
        val context = KeyboardInputContext(isPhoneField = true)
        val clips = listOf(
            createClip(id = 1, content = "Pinned Text", type = ClipType.TEXT, isPinned = true, updatedAt = baseNow),
            createClip(id = 2, content = "+1234567890", type = ClipType.PHONE, updatedAt = baseNow - 1000L),
        )

        val result = SmartOrdering.rankClipsForContext(clips, context, baseNow)
        assertEquals(2L, result[0].id)
        assertEquals(1L, result[1].id)
    }

    @Test
    fun rankClips_standardFallback_pinnedFirstThenNewest() {
        val context = KeyboardInputContext()
        val clips = listOf(
            createClip(id = 1, content = "Old unpinned", updatedAt = baseNow - 10000L),
            createClip(id = 2, content = "New unpinned", updatedAt = baseNow - 1000L),
            createClip(id = 3, content = "Pinned older", isPinned = true, updatedAt = baseNow - 5000L),
            createClip(id = 4, content = "Pinned newer", isPinned = true, updatedAt = baseNow - 2000L),
        )

        val result = SmartOrdering.rankClipsForContext(clips, context, baseNow)
        val order = result.map { it.id }
        assertEquals(listOf(4L, 3L, 2L, 1L), order)
    }

    @Test
    fun rankClips_stableTieBreaker_ordersByIdDescending() {
        val context = KeyboardInputContext()
        val clips = listOf(
            createClip(id = 10, updatedAt = baseNow),
            createClip(id = 20, updatedAt = baseNow),
            createClip(id = 15, updatedAt = baseNow),
        )

        val result = SmartOrdering.rankClipsForContext(clips, context, baseNow)
        val order = result.map { it.id }
        assertEquals(listOf(20L, 15L, 10L), order)
    }
}

