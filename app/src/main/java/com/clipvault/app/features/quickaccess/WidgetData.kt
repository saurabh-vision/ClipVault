package com.clipvault.app.features.quickaccess

import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipType

/**
 * Pure functions for selecting, ranking, and formatting clips displayed on home-screen
 * widgets and the Quick Clips panel.
 *
 * Rules:
 * - Excludes trashed, expired, sensitive, and OTP clips (quick surfaces are casual).
 * - Prioritizes pinned items, then favorites (if enabled), then recency.
 * - Respects the user's preference to hide raw clip text on launcher widgets.
 */
object WidgetData {

    const val DEFAULT_PANEL_LIMIT = 10
    const val DEFAULT_WIDGET_LIMIT = 5

    /**
     * Filters and ranks clips for quick access widgets and panels.
     */
    fun filterAndRankClips(
        clips: List<Clip>,
        limit: Int = DEFAULT_WIDGET_LIMIT,
        includeFavorites: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<Clip> {
        val eligible = clips.filter { clip ->
            !clip.isTrashed &&
                (clip.expiresAt == null || clip.expiresAt > nowMillis) &&
                !clip.isSensitive &&
                clip.type != ClipType.OTP
        }

        val pinned = eligible.filter { it.isPinned }.sortedByDescending { it.createdAt }

        val favorites = if (includeFavorites) {
            eligible.filter { it.isFavorite && !it.isPinned }.sortedByDescending { it.createdAt }
        } else {
            emptyList()
        }

        val recents = eligible.filter {
            !it.isPinned && (!includeFavorites || !it.isFavorite)
        }.sortedByDescending { it.createdAt }

        return (pinned + favorites + recents).take(limit.coerceAtLeast(1))
    }

    /**
     * Formats preview text respecting the "Show clip text on widgets" privacy preference.
     */
    fun formatWidgetPreview(clip: Clip, showText: Boolean): String {
        return if (showText) {
            clip.preview(80)
        } else {
            "[${clip.type.name}]"
        }
    }
}

