package com.clipvault.app.features.clips

import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.ToolsSettings
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.data.local.dao.ClipCounts
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.features.tools.LaunchResult
import com.clipvault.app.features.tools.UpiPaymentInfo
import com.clipvault.app.features.tools.UrlAssessment
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Filter categories for clipboard history.
 */
enum class ClipFilter {
    ALL,
    PINNED,
    FAVORITES,
    OTP,
    URL,
    PHONE,
    EMAIL,
    UPI,
    TRASH,
    OTHER,
}

/**
 * Filter options for restricting clipboard queries by creation/update recency.
 */
enum class DateFilter {
    ANY,
    TODAY,
    LAST_7_DAYS,
    LAST_30_DAYS,
}

private const val MILLIS_IN_DAY: Long = 86_400_000L
private const val DAYS_7_MILLIS: Long = 7L * MILLIS_IN_DAY
private const val DAYS_30_MILLIS: Long = 30L * MILLIS_IN_DAY

/**
 * Resolves the minimum timestamp cutoff in milliseconds for [dateFilter].
 * Returns null if [dateFilter] is [DateFilter.ANY].
 */
fun resolveDateFilterMinMillis(
    dateFilter: DateFilter,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): Long? {
    return when (dateFilter) {
        DateFilter.ANY -> null
        DateFilter.TODAY -> {
            Instant.ofEpochMilli(nowMillis)
                .atZone(zoneId)
                .toLocalDate()
                .atStartOfDay(zoneId)
                .toInstant()
                .toEpochMilli()
        }
        DateFilter.LAST_7_DAYS -> {
            nowMillis - DAYS_7_MILLIS
        }
        DateFilter.LAST_30_DAYS -> {
            nowMillis - DAYS_30_MILLIS
        }
    }
}

/**
 * Transient user-facing messages and actions (e.g., snackbar alerts).
 */
sealed interface UiMessage {
    data class MovedToTrash(val count: Int, val ids: List<Long>) : UiMessage
    data class Restored(val count: Int) : UiMessage
    data class DeletedPermanently(val count: Int) : UiMessage
    data object TrashEmptied : UiMessage
    data object Copied : UiMessage
    data class CopiedWithClear(val delay: ClearDelay) : UiMessage
    data class ExpiryUpdated(val hasExpiry: Boolean) : UiMessage
    data class SmartActionError(val result: LaunchResult) : UiMessage
    data object SavedAsNewClip : UiMessage
    data object MergedSaved : UiMessage
    data object NothingToMergeOrCopy : UiMessage
    data class CopiedCount(val copiedCount: Int, val skippedSensitiveCount: Int) : UiMessage
    data class Error(val message: String) : UiMessage
}

/**
 * UI state for the clipboard screen.
 */
data class ClipboardUiState(
    val clips: List<Clip> = emptyList(),
    val filter: ClipFilter = ClipFilter.ALL,
    val selectedIds: Set<Long> = emptySet(),
    val isSelectionMode: Boolean = false,
    val isLoading: Boolean = true,
    val counts: ClipCounts = ClipCounts(activeCount = 0, trashCount = 0),
    val userMessage: UiMessage? = null,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val matchedTerms: List<String> = emptyList(),
    val dateFilter: DateFilter = DateFilter.ANY,
    val recentSearches: List<String> = emptyList(),
    val trashRetention: TrashRetention = TrashRetention.DEFAULT,
    val nowMillis: Long = 0L,
    val selectedFolderId: Long? = null,
    val folders: List<com.clipvault.app.features.folders.FolderWithCount> = emptyList(),
    val foldersMap: Map<Long, com.clipvault.app.features.folders.Folder> = emptyMap(),
    val toolsSettings: ToolsSettings = ToolsSettings(),
    val pendingUpiConfirm: UpiPaymentInfo? = null,
    val pendingLookalikeConfirm: UrlAssessment? = null,
    val setupStatus: SetupStatus = SetupStatus(),
)

/**
 * First-run setup completeness state displayed on the home screen if any step is unfinished.
 */
data class SetupStatus(
    val isKeyboardEnabled: Boolean = true,
    val isKeyboardSelected: Boolean = true,
    val isVaultSetUp: Boolean = true,
    val isTileConfirmed: Boolean = false,
    val isOemDevice: Boolean = false,
    val isOemTipDismissed: Boolean = true,
    val oemName: String = "",
) {
    val isComplete: Boolean
        get() = (isKeyboardEnabled && isKeyboardSelected) || isTileConfirmed
}

/**
 * Recency sections for grouping clipboard history.
 */
enum class ClipSectionType {
    PINNED,
    TODAY,
    YESTERDAY,
    THIS_WEEK,
    EARLIER,
}

/**
 * Visual section containing a header title and list of clips.
 */
data class ClipSection(
    val type: ClipSectionType,
    val titleRes: Int,
    val clips: List<Clip>,
)

/**
 * Pure function grouping clips into recency sections: Pinned, Today, Yesterday, Earlier.
 *
 * Rules:
 * - Pinned clips appear in a dedicated section ONLY when [filter] is [ClipFilter.ALL].
 * - Recency groupings are calculated using [zoneId] and [nowMillis] for timezone and DST safety.
 */
fun groupClipsByRecency(
    clips: List<Clip>,
    filter: ClipFilter,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<ClipSection> {
    if (clips.isEmpty()) return emptyList()

    val result = mutableListOf<ClipSection>()

    val (pinnedClips, unpinnedClips) = if (filter == ClipFilter.ALL) {
        val pinned = clips.filter { it.isPinned }
        val unpinned = clips.filter { !it.isPinned }
        if (pinned.isNotEmpty()) {
            result.add(
                ClipSection(
                    type = ClipSectionType.PINNED,
                    titleRes = R.string.section_pinned,
                    clips = pinned,
                ),
            )
        }
        pinned to unpinned
    } else {
        emptyList<Clip>() to clips
    }

    val todayDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    val yesterdayDate = todayDate.minusDays(1)
    val weekCutoffDate = todayDate.minusDays(7)

    val todayClips = mutableListOf<Clip>()
    val yesterdayClips = mutableListOf<Clip>()
    val thisWeekClips = mutableListOf<Clip>()
    val earlierClips = mutableListOf<Clip>()

    unpinnedClips.forEach { clip ->
        val clipDate = Instant.ofEpochMilli(clip.updatedAt).atZone(zoneId).toLocalDate()
        when {
            clipDate == todayDate -> todayClips.add(clip)
            clipDate == yesterdayDate -> yesterdayClips.add(clip)
            clipDate.isAfter(weekCutoffDate) && clipDate.isBefore(yesterdayDate) -> thisWeekClips.add(clip)
            else -> earlierClips.add(clip)
        }
    }

    if (todayClips.isNotEmpty()) {
        result.add(
            ClipSection(
                type = ClipSectionType.TODAY,
                titleRes = R.string.section_today,
                clips = todayClips,
            ),
        )
    }

    if (yesterdayClips.isNotEmpty()) {
        result.add(
            ClipSection(
                type = ClipSectionType.YESTERDAY,
                titleRes = R.string.section_yesterday,
                clips = yesterdayClips,
            ),
        )
    }

    if (thisWeekClips.isNotEmpty()) {
        result.add(
            ClipSection(
                type = ClipSectionType.THIS_WEEK,
                titleRes = R.string.section_this_week,
                clips = thisWeekClips,
            ),
        )
    }

    if (earlierClips.isNotEmpty()) {
        result.add(
            ClipSection(
                type = ClipSectionType.EARLIER,
                titleRes = R.string.section_earlier,
                clips = earlierClips,
            ),
        )
    }

    return result
}

private const val ONE_MINUTE_MILLIS = 60_000L
private const val ONE_HOUR_MILLIS = 3_600_000L

/**
 * Pure function formatting a timestamp into a human-readable relative time string.
 */
fun formatRelativeTime(
    timestamp: Long,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val diffMillis = (nowMillis - timestamp).coerceAtLeast(0L)

    if (diffMillis < ONE_MINUTE_MILLIS) {
        return "Just now"
    }

    if (diffMillis < ONE_HOUR_MILLIS) {
        val minutes = (diffMillis / ONE_MINUTE_MILLIS).toInt()
        return "$minutes min ago"
    }

    val nowZDT = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
    val clipZDT = Instant.ofEpochMilli(timestamp).atZone(zoneId)

    val today = nowZDT.toLocalDate()
    val clipDate = clipZDT.toLocalDate()

    if (clipDate == today) {
        val hours = (diffMillis / ONE_HOUR_MILLIS).toInt()
        return if (hours <= 1) "1 hour ago" else "$hours hours ago"
    }

    if (clipDate == today.minusDays(1)) {
        return "Yesterday"
    }

    val pattern = if (clipDate.year == today.year) "MMM d" else "MMM d, yyyy"
    return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(clipZDT)
}

/**
 * State representing remaining time before a trashed item is permanently deleted.
 */
sealed interface TrashExpiryStatus {
    data object Never : TrashExpiryStatus
    data object Today : TrashExpiryStatus
    data object Overdue : TrashExpiryStatus
    data class DaysLeft(val days: Int) : TrashExpiryStatus
}

/**
 * Pure calculation utilities for soft-deleted trash items retention.
 */
object TrashRetentionFormatter {
    const val MILLIS_PER_DAY: Long = 86_400_000L

    /**
     * Determines the expiry status of a soft-deleted item given its deletion timestamp,
     * the active retention policy, and current time.
     */
    fun computeStatus(
        deletedAt: Long,
        retention: TrashRetention,
        now: Long,
    ): TrashExpiryStatus {
        val retentionDays = retention.days ?: return TrashExpiryStatus.Never
        val expiryTime = deletedAt + (retentionDays.toLong() * MILLIS_PER_DAY)
        val millisRemaining = expiryTime - now

        return when {
            millisRemaining < 0 -> TrashExpiryStatus.Overdue
            millisRemaining < MILLIS_PER_DAY -> TrashExpiryStatus.Today
            else -> {
                // Round up so e.g. 1.2 days remaining shows as 2 days
                val days = ((millisRemaining + MILLIS_PER_DAY - 1) / MILLIS_PER_DAY).toInt()
                TrashExpiryStatus.DaysLeft(days)
            }
        }
    }
}

