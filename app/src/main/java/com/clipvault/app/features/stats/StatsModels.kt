package com.clipvault.app.features.stats

import androidx.compose.runtime.Immutable
import com.clipvault.app.data.local.entity.ClipType

/**
 * Period options for filtering local telemetry counters.
 */
enum class StatsPeriod {
    THIS_MONTH,
    LAST_MONTH,
    ALL_TIME,
}

/**
 * UI state for the Stats screen displaying aggregate counts, DB metrics, and type distribution.
 */
@Immutable
data class StatsUiState(
    val isLoading: Boolean = true,
    val isEnabled: Boolean = true,
    val selectedPeriod: StatsPeriod = StatsPeriod.THIS_MONTH,
    val periodTotals: StatsPeriodTotals = StatsPeriodTotals(),
    val currentMonthLabel: String = "",
    val totalActiveClips: Int = 0,
    val pinnedClips: Int = 0,
    val favoriteClips: Int = 0,
    val trashClips: Int = 0,
    val templateCount: Int = 0,
    val storageSizeBytes: Long = 0L,
    val formattedStorageSize: String = "0 B",
    val typeCounts: Map<ClipType, Int> = emptyMap(),
    val showResetDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val showTableView: Boolean = false,
)

