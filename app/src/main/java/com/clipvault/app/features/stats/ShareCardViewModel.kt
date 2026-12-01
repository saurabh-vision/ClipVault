package com.clipvault.app.features.stats

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.AppDatabase
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.migration.DatabaseHeaderDetector
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.privacy.PackageInspector
import com.clipvault.app.features.privacy.PrivacyCheckEvaluator
import com.clipvault.app.features.privacy.PrivacyConstants
import com.clipvault.app.features.privacy.TrackerDenylist
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

data class ShareCardUiState(
    val cardType: ShareCardType = ShareCardType.PRIVACY,
    val selectedTheme: CardTheme = CardTheme.DARK,
    val selectedPeriod: StatsPeriod = StatsPeriod.ALL_TIME,
    val isRendering: Boolean = true,
    val bitmap: Bitmap? = null,
    val plan: CardDrawPlan? = null,
    val isExporting: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
@Suppress("LongParameterList", "TooManyFunctions")
class ShareCardViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle,
    private val packageInspector: PackageInspector,
    private val databaseProvider: DatabaseProvider,
    private val statsCounters: StatsCounters,
    private val clipRepository: ClipRepository,
    private val timeProvider: TimeProvider,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val initialType: ShareCardType = savedStateHandle.get<String>("type")?.let {
        runCatching { ShareCardType.valueOf(it) }.getOrDefault(ShareCardType.PRIVACY)
    } ?: ShareCardType.PRIVACY

    private val initialPeriod: StatsPeriod = savedStateHandle.get<String>("period")?.let {
        runCatching { StatsPeriod.valueOf(it) }.getOrDefault(StatsPeriod.ALL_TIME)
    } ?: StatsPeriod.ALL_TIME

    private val _uiState = MutableStateFlow(
        ShareCardUiState(
            cardType = initialType,
            selectedPeriod = initialPeriod,
        ),
    )
    val uiState: StateFlow<ShareCardUiState> = _uiState.asStateFlow()

    private val monthFormatter = DateTimeFormatter.ofPattern("yyyy-MM")
    private val displayMonthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

    init {
        generateCard()
    }

    fun setTheme(theme: CardTheme) {
        if (_uiState.value.selectedTheme == theme) return
        _uiState.update { it.copy(selectedTheme = theme) }
        generateCard()
    }

    fun setPeriod(period: StatsPeriod) {
        if (_uiState.value.selectedPeriod == period) return
        _uiState.update { it.copy(selectedPeriod = period) }
        generateCard()
    }

    fun generateCard() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRendering = true) }

            val currentState = _uiState.value
            val plan = withContext(ioDispatcher) {
                if (currentState.cardType == ShareCardType.PRIVACY) {
                    buildPrivacyPlan(currentState.selectedTheme)
                } else {
                    buildStatsPlan(currentState.selectedPeriod, currentState.selectedTheme)
                }
            }

            val bitmap = withContext(ioDispatcher) {
                ShareCardRenderer.render(plan)
            }

            _uiState.update {
                it.copy(
                    isRendering = false,
                    plan = plan,
                    bitmap = bitmap,
                )
            }
        }
    }

    private suspend fun buildPrivacyPlan(theme: CardTheme): CardDrawPlan {
        val snapshot = packageInspector.getSnapshot()
        val (hasReport, isClean, depCount) = loadDependencyReport()
        val headerType = valDbHeaderType()
        val dbState = databaseProvider.state.value

        val checks = PrivacyCheckEvaluator.evaluate(
            snapshot = snapshot,
            databaseState = dbState,
            dbHeaderType = headerType,
            hasDependencyReport = hasReport,
            isDependencyReportClean = isClean,
            dependencyCount = depCount,
        )

        return ShareCardPlanGenerator.createPrivacyPlan(
            snapshot = snapshot,
            checks = checks,
            repoUrl = PrivacyConstants.REPO_URL,
            theme = theme,
        )
    }

    private suspend fun buildStatsPlan(period: StatsPeriod, theme: CardTheme): CardDrawPlan {
        val monthlyMap = statsCounters.monthlyStatsFlow.first()
        val counts = clipRepository.observeCounts().first()
        val dbSize = calculateDbSizeBytes()
        val formattedSize = formatByteSize(dbSize)

        val (totals, monthLabel) = calculatePeriodTotals(monthlyMap, period)

        return ShareCardPlanGenerator.createStatsPlan(
            monthLabel = monthLabel,
            totals = totals,
            totalActiveClips = counts.activeCount,
            storageSize = formattedSize,
            theme = theme,
        )
    }

    private fun calculatePeriodTotals(
        monthlyMap: Map<String, MonthlyStats>,
        period: StatsPeriod,
    ): Pair<StatsPeriodTotals, String> {
        val now = ZonedDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(timeProvider.nowMillis()),
            java.time.ZoneId.systemDefault(),
        )

        return when (period) {
            StatsPeriod.THIS_MONTH -> {
                val currentMonthKey = now.format(monthFormatter)
                val stats = monthlyMap[currentMonthKey] ?: MonthlyStats(currentMonthKey)
                val totals = StatsPeriodTotals(
                    captured = stats.captured,
                    merged = stats.merged,
                    expiredDeleted = stats.expiredDeleted,
                    clipboardAutoCleared = stats.clipboardAutoCleared,
                    sensitiveBlocked = stats.sensitiveBlocked,
                    shared = stats.shared,
                )
                totals to now.format(displayMonthFormatter)
            }
            StatsPeriod.LAST_MONTH -> {
                val prevMonthKey = now.minusMonths(1).format(monthFormatter)
                val stats = monthlyMap[prevMonthKey] ?: MonthlyStats(prevMonthKey)
                val totals = StatsPeriodTotals(
                    captured = stats.captured,
                    merged = stats.merged,
                    expiredDeleted = stats.expiredDeleted,
                    clipboardAutoCleared = stats.clipboardAutoCleared,
                    sensitiveBlocked = stats.sensitiveBlocked,
                    shared = stats.shared,
                )
                totals to now.minusMonths(1).format(displayMonthFormatter)
            }
            StatsPeriod.ALL_TIME -> {
                val totals = StatsPeriodTotals(
                    captured = monthlyMap.values.sumOf { it.captured },
                    merged = monthlyMap.values.sumOf { it.merged },
                    expiredDeleted = monthlyMap.values.sumOf { it.expiredDeleted },
                    clipboardAutoCleared = monthlyMap.values.sumOf { it.clipboardAutoCleared },
                    sensitiveBlocked = monthlyMap.values.sumOf { it.sensitiveBlocked },
                    shared = monthlyMap.values.sumOf { it.shared },
                )
                totals to "All Time"
            }
        }
    }

    private fun calculateDbSizeBytes(): Long {
        return try {
            val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            val walFile = File(dbFile.path + "-wal")
            val shmFile = File(dbFile.path + "-shm")
            var size = 0L
            if (dbFile.exists()) size += dbFile.length()
            if (walFile.exists()) size += walFile.length()
            if (shmFile.exists()) size += shmFile.length()
            size
        } catch (_: Exception) {
            0L
        }
    }

    private fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    private fun valDbHeaderType() = try {
        val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        DatabaseHeaderDetector.detect(dbFile)
    } catch (_: Exception) {
        com.clipvault.app.data.local.migration.DatabaseHeaderType.PLAIN_SQLITE
    }

    private fun loadDependencyReport(): Triple<Boolean, Boolean, Int> {
        return try {
            context.assets.open("dependencies.txt").use { stream ->
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    val lines = reader.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .toList()

                    val hasTrackers = lines.any { TrackerDenylist.isDenylisted(it) }
                    Triple(true, !hasTrackers, lines.size)
                }
            }
        } catch (_: Exception) {
            Triple(false, false, 0)
        }
    }

    suspend fun prepareShareUri(): Uri? {
        val bitmap = _uiState.value.bitmap ?: return null
        return withContext(ioDispatcher) {
            try {
                ShareCardFileHelper.writeToShareCache(context, bitmap)
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun saveCardToUri(targetUri: Uri): Boolean {
        val bitmap = _uiState.value.bitmap ?: return false
        return withContext(ioDispatcher) {
            try {
                val outputStream = context.contentResolver.openOutputStream(targetUri) ?: return@withContext false
                ShareCardFileHelper.saveToStream(bitmap, outputStream)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}

