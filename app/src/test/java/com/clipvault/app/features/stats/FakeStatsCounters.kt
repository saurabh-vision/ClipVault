package com.clipvault.app.features.stats

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeStatsCounters(
    initialKeepCounters: Boolean = true,
    initialMonthlyStats: Map<String, MonthlyStats> = emptyMap(),
) : StatsCounters {

    private val _keepUsageCounters = MutableStateFlow(initialKeepCounters)
    override val keepUsageCountersFlow: Flow<Boolean> = _keepUsageCounters.asStateFlow()

    private val _monthlyStats = MutableStateFlow(initialMonthlyStats)
    override val monthlyStatsFlow: Flow<Map<String, MonthlyStats>> = _monthlyStats.asStateFlow()

    var activeMonthKey: String = "2026-11"

    override fun increment(type: StatsCounterType, amount: Int) {
        record(type, amount.toLong())
    }

    override fun record(type: StatsCounterType, amount: Long) {
        if (!_keepUsageCounters.value || amount <= 0L) return

        _monthlyStats.update { current ->
            val updated = current.toMutableMap()
            val month = updated[activeMonthKey] ?: MonthlyStats(activeMonthKey)
            updated[activeMonthKey] = when (type) {
                StatsCounterType.CAPTURED -> month.copy(captured = month.captured + amount)
                StatsCounterType.MERGED -> month.copy(merged = month.merged + amount)
                StatsCounterType.EXPIRED_DELETED -> month.copy(expiredDeleted = month.expiredDeleted + amount)
                StatsCounterType.CLIPBOARD_AUTO_CLEARED ->
                    month.copy(clipboardAutoCleared = month.clipboardAutoCleared + amount)
                StatsCounterType.SENSITIVE_BLOCKED ->
                    month.copy(sensitiveBlocked = month.sensitiveBlocked + amount)
                StatsCounterType.SHARED -> month.copy(shared = month.shared + amount)
            }
            updated
        }
    }

    override suspend fun setKeepUsageCounters(enabled: Boolean) {
        _keepUsageCounters.value = enabled
    }

    suspend fun clearAllStats() {
        _monthlyStats.value = emptyMap()
    }

    override suspend fun resetCounters() {
        clearAllStats()
    }

    override suspend fun deleteCounters() {
        clearAllStats()
    }

    override suspend fun flushDebounced() {
        // No-op for in-memory fake
    }
}
