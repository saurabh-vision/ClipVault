package com.clipvault.app.features.stats

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.di.ApplicationScope
import com.clipvault.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Metric categories recorded as local aggregate numbers.
 */
enum class StatsCounterType(val key: String) {
    CAPTURED("captured"),
    MERGED("merged"),
    EXPIRED_DELETED("expired_deleted"),
    CLIPBOARD_AUTO_CLEARED("clipboard_auto_cleared"),
    SENSITIVE_BLOCKED("sensitive_blocked"),
    SHARED("shared"),
}

/**
 * Aggregate counts for a single month bucket ("yyyy-MM").
 */
data class MonthlyStats(
    val monthKey: String = "",
    val captured: Long = 0L,
    val merged: Long = 0L,
    val expiredDeleted: Long = 0L,
    val clipboardAutoCleared: Long = 0L,
    val sensitiveBlocked: Long = 0L,
    val shared: Long = 0L,
)

/**
 * Aggregated total counts summed over a specific period.
 */
data class StatsPeriodTotals(
    val captured: Long = 0L,
    val merged: Long = 0L,
    val expiredDeleted: Long = 0L,
    val clipboardAutoCleared: Long = 0L,
    val sensitiveBlocked: Long = 0L,
    val shared: Long = 0L,
)

/**
 * Contract for managing local usage counter telemetry.
 */
interface StatsCounters {
    val keepUsageCountersFlow: Flow<Boolean>
    val monthlyStatsFlow: Flow<Map<String, MonthlyStats>>

    fun increment(type: StatsCounterType, amount: Int = 1) {
        record(type, amount.toLong())
    }
    fun record(type: StatsCounterType, amount: Long = 1)
    suspend fun setKeepUsageCounters(enabled: Boolean)
    suspend fun resetCounters()
    suspend fun deleteCounters()
    suspend fun flushDebounced()
}

private val Context.statsPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_stats_preferences",
)

@Singleton
@Suppress("TooManyFunctions")
class DefaultStatsCounters @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val timeProvider: TimeProvider,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : StatsCounters {

    private val dataStore = context.statsPreferencesDataStore
    private val monthFormatter = DateTimeFormatter.ofPattern("yyyy-MM")

    private val buffer = ConcurrentHashMap<Pair<String, StatsCounterType>, Long>()
    private val bufferMutex = Mutex()
    private var flushJob: Job? = null
    private val isEnabledCache = AtomicBoolean(true)

    override val keepUsageCountersFlow: Flow<Boolean> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[KEY_KEEP_COUNTERS] ?: true
        }

    override val monthlyStatsFlow: Flow<Map<String, MonthlyStats>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            parseMonthlyStats(preferences)
        }

    init {
        appScope.launch(ioDispatcher) {
            keepUsageCountersFlow.distinctUntilChanged().collect { enabled ->
                isEnabledCache.set(enabled)
            }
        }
    }

    override fun increment(type: StatsCounterType, amount: Int) {
        record(type, amount.toLong())
    }

    override fun record(type: StatsCounterType, amount: Long) {
        if (amount <= 0 || !isEnabledCache.get()) return

        val monthKey = currentMonthKey()
        buffer.merge(monthKey to type, amount) { a, b -> a + b }

        scheduleDebouncedFlush()
    }

    private fun scheduleDebouncedFlush() {
        appScope.launch {
            bufferMutex.withLock {
                flushJob?.cancel()
                flushJob = appScope.launch(ioDispatcher) {
                    delay(DEBOUNCE_DELAY_MILLIS)
                    flushInternal()
                }
            }
        }
    }

    override suspend fun flushDebounced() = withContext(ioDispatcher) {
        bufferMutex.withLock {
            flushJob?.cancel()
            flushJob = null
            flushInternal()
        }
    }

    private suspend fun flushInternal() {
        if (buffer.isEmpty() || !isEnabledCache.get()) return

        val snapshot = HashMap<Pair<String, StatsCounterType>, Long>()
        buffer.forEach { (key, count) ->
            if (count > 0) snapshot[key] = count
        }
        snapshot.keys.forEach { buffer.remove(it) }

        if (snapshot.isEmpty()) return

        try {
            dataStore.edit { prefs ->
                snapshot.forEach { (pair, delta) ->
                    val (month, type) = pair
                    val prefKey = longPreferencesKey("count_${month}_${type.key}")
                    val currentVal = prefs[prefKey] ?: 0L
                    prefs[prefKey] = currentVal + delta
                }
                pruneOldMonths(prefs)
            }
        } catch (_: Exception) {
            // Re-queue snapshot into buffer so counts are not lost on transient error
            snapshot.forEach { (pair, delta) ->
                buffer.merge(pair, delta) { a, b -> a + b }
            }
        }
    }

    override suspend fun setKeepUsageCounters(enabled: Boolean) = withContext(ioDispatcher) {
        isEnabledCache.set(enabled)
        try {
            dataStore.edit { preferences ->
                preferences[KEY_KEEP_COUNTERS] = enabled
            }
        } catch (_: Exception) {
            // Fail closed
        }
        if (!enabled) {
            buffer.clear()
        }
    }

    override suspend fun resetCounters() {
        withContext(ioDispatcher) {
            buffer.clear()
            try {
                dataStore.edit { preferences ->
                    val countKeys = preferences.asMap().keys.filter { it.name.startsWith("count_") }
                    countKeys.forEach { preferences.remove(it) }
                }
            } catch (_: Exception) {
                // Fail closed
            }
        }
    }

    override suspend fun deleteCounters() {
        resetCounters()
    }

    private fun currentMonthKey(): String {
        val instant = java.time.Instant.ofEpochMilli(timeProvider.nowMillis())
        return monthFormatter.withZone(java.time.ZoneId.systemDefault()).format(instant)
    }

    private fun pruneOldMonths(preferences: androidx.datastore.preferences.core.MutablePreferences) {
        val countKeys = preferences.asMap().keys.filter { it.name.startsWith("count_") }
        val monthKeys = countKeys.mapNotNull { key ->
            val parts = key.name.split("_")
            if (parts.size >= 2) parts[1] else null
        }.distinct().sortedDescending()

        if (monthKeys.size > MAX_MONTHS_KEPT) {
            val toPrune = monthKeys.drop(MAX_MONTHS_KEPT).toSet()
            countKeys.forEach { key ->
                val month = key.name.split("_").getOrNull(1)
                if (month in toPrune) {
                    preferences.remove(key)
                }
            }
        }
    }

    @Suppress("NestedBlockDepth")
    private fun parseMonthlyStats(preferences: Preferences): Map<String, MonthlyStats> {
        val map = mutableMapOf<String, MutableMap<StatsCounterType, Long>>()

        preferences.asMap().forEach { (key, value) ->
            if (key.name.startsWith("count_") && value is Long) {
                // Key format: count_yyyy-MM_type
                val parts = key.name.split("_", limit = 3)
                if (parts.size == 3) {
                    val month = parts[1]
                    val typeStr = parts[2]
                    val type = StatsCounterType.entries.firstOrNull { it.key == typeStr }
                    if (type != null) {
                        map.getOrPut(month) { mutableMapOf() }[type] = value
                    }
                }
            }
        }

        return map.mapValues { (month, counts) ->
            MonthlyStats(
                monthKey = month,
                captured = counts[StatsCounterType.CAPTURED] ?: 0L,
                merged = counts[StatsCounterType.MERGED] ?: 0L,
                expiredDeleted = counts[StatsCounterType.EXPIRED_DELETED] ?: 0L,
                clipboardAutoCleared = counts[StatsCounterType.CLIPBOARD_AUTO_CLEARED] ?: 0L,
                sensitiveBlocked = counts[StatsCounterType.SENSITIVE_BLOCKED] ?: 0L,
                shared = counts[StatsCounterType.SHARED] ?: 0L,
            )
        }
    }

    companion object {
        val KEY_KEEP_COUNTERS = booleanPreferencesKey("stats_keep_counters")
        const val MAX_MONTHS_KEPT = 12
        const val DEBOUNCE_DELAY_MILLIS = 2000L
    }
}

