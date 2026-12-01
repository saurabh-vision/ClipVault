package com.clipvault.app.features.stats

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.AppDatabase
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.templates.TemplateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
@Suppress("LongParameterList", "TooManyFunctions")
class StatsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val statsCounters: StatsCounters,
    private val clipRepository: ClipRepository,
    private val templateRepository: TemplateRepository,
    private val timeProvider: TimeProvider,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()

    private val monthFormatter = DateTimeFormatter.ofPattern("yyyy-MM")
    private val displayMonthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

    init {
        observeData()
    }

    private fun observeData() {
        viewModelScope.launch {
            combine(
                statsCounters.keepUsageCountersFlow,
                statsCounters.monthlyStatsFlow,
                clipRepository.observeActive(),
                clipRepository.observeCounts(),
                templateRepository.observeTemplates(),
            ) { enabled, monthlyMap, activeClips, counts, templates ->
                val period = _uiState.value.selectedPeriod
                val (totals, monthLabel) = calculatePeriodTotals(monthlyMap, period)
                val typeMap = activeClips.groupBy { it.type }.mapValues { it.value.size }
                val dbSize = calculateDbSizeBytes()

                _uiState.value.copy(
                    isLoading = false,
                    isEnabled = enabled,
                    selectedPeriod = period,
                    periodTotals = totals,
                    currentMonthLabel = monthLabel,
                    totalActiveClips = counts.activeCount,
                    pinnedClips = activeClips.count { it.isPinned },
                    favoriteClips = activeClips.count { it.isFavorite },
                    trashClips = counts.trashCount,
                    templateCount = templates.size,
                    storageSizeBytes = dbSize,
                    formattedStorageSize = formatByteSize(dbSize),
                    typeCounts = typeMap,
                )
            }.collect { updatedState ->
                _uiState.value = updatedState
            }
        }
    }

    fun selectPeriod(period: StatsPeriod) {
        viewModelScope.launch {
            _uiState.update { current ->
                val monthlyMap = withContext(ioDispatcher) {
                    val map = mutableMapOf<String, MonthlyStats>()
                    // Recompute period totals from current state
                    map
                }
                current.copy(selectedPeriod = period)
            }
            // Trigger refresh
            refreshPeriodTotals(period)
        }
    }

    private fun refreshPeriodTotals(period: StatsPeriod) {
        viewModelScope.launch {
            statsCounters.monthlyStatsFlow.collect { monthlyMap ->
                val (totals, monthLabel) = calculatePeriodTotals(monthlyMap, period)
                _uiState.update {
                    it.copy(
                        selectedPeriod = period,
                        periodTotals = totals,
                        currentMonthLabel = monthLabel,
                    )
                }
            }
        }
    }

    fun setKeepUsageCounters(enabled: Boolean) {
        viewModelScope.launch {
            statsCounters.setKeepUsageCounters(enabled)
        }
    }

    fun resetCounters() {
        viewModelScope.launch {
            statsCounters.resetCounters()
            _uiState.update { it.copy(showResetDialog = false) }
        }
    }

    fun deleteCounters() {
        viewModelScope.launch {
            statsCounters.deleteCounters()
            _uiState.update { it.copy(showDeleteDialog = false) }
        }
    }

    fun setShowResetDialog(show: Boolean) {
        _uiState.update { it.copy(showResetDialog = show) }
    }

    fun setShowDeleteDialog(show: Boolean) {
        _uiState.update { it.copy(showDeleteDialog = show) }
    }

    fun setShowTableView(show: Boolean) {
        _uiState.update { it.copy(showTableView = show) }
    }

    private fun calculatePeriodTotals(
        monthlyMap: Map<String, MonthlyStats>,
        period: StatsPeriod,
    ): Pair<StatsPeriodTotals, String> {
        val now = ZonedDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(timeProvider.nowMillis()),
            java.time.ZoneId.systemDefault(),
        )
        val currentMonthKey = monthFormatter.format(now)
        val lastMonthKey = monthFormatter.format(now.minusMonths(1))

        return when (period) {
            StatsPeriod.THIS_MONTH -> {
                val stats = monthlyMap[currentMonthKey] ?: MonthlyStats(currentMonthKey)
                val label = displayMonthFormatter.format(now)
                StatsPeriodTotals(
                    captured = stats.captured,
                    merged = stats.merged,
                    expiredDeleted = stats.expiredDeleted,
                    clipboardAutoCleared = stats.clipboardAutoCleared,
                    sensitiveBlocked = stats.sensitiveBlocked,
                    shared = stats.shared,
                ) to label
            }
            StatsPeriod.LAST_MONTH -> {
                val stats = monthlyMap[lastMonthKey] ?: MonthlyStats(lastMonthKey)
                val label = displayMonthFormatter.format(now.minusMonths(1))
                StatsPeriodTotals(
                    captured = stats.captured,
                    merged = stats.merged,
                    expiredDeleted = stats.expiredDeleted,
                    clipboardAutoCleared = stats.clipboardAutoCleared,
                    sensitiveBlocked = stats.sensitiveBlocked,
                    shared = stats.shared,
                ) to label
            }
            StatsPeriod.ALL_TIME -> {
                var c = 0L
                var m = 0L
                var e = 0L
                var cl = 0L
                var s = 0L
                var sh = 0L
                monthlyMap.values.forEach {
                    c += it.captured
                    m += it.merged
                    e += it.expiredDeleted
                    cl += it.clipboardAutoCleared
                    s += it.sensitiveBlocked
                    sh += it.shared
                }
                StatsPeriodTotals(
                    captured = c,
                    merged = m,
                    expiredDeleted = e,
                    clipboardAutoCleared = cl,
                    sensitiveBlocked = s,
                    shared = sh,
                ) to "All Time (12 Months)"
            }
        }
    }

    private fun calculateDbSizeBytes(): Long {
        return try {
            val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            val walFile = File("${dbFile.path}-wal")
            val shmFile = File("${dbFile.path}-shm")
            listOf(dbFile, walFile, shmFile)
                .filter { it.exists() }
                .sumOf { it.length() }
        } catch (_: Exception) {
            0L
        }
    }

    private fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
        val index = digitGroups.coerceIn(0, units.size - 1)
        val value = bytes / Math.pow(1024.0, index.toDouble())
        return if (index == 0) "$bytes B" else String.format(Locale.US, "%.1f %s", value, units[index])
    }
}

