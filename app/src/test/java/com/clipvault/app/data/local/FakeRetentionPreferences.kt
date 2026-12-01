package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory test double for [RetentionPreferences].
 */
class FakeRetentionPreferences(
    initialSettings: RetentionSettings = RetentionSettings(),
) : RetentionPreferences {

    private val _settings = MutableStateFlow(initialSettings)
    override val retentionSettingsFlow: Flow<RetentionSettings> = _settings.asStateFlow()

    override suspend fun setTrashRetention(retention: TrashRetention) {
        _settings.update { it.copy(trashRetention = retention) }
    }

    override suspend fun setHistoryRetention(retention: HistoryRetention) {
        _settings.update { it.copy(historyRetention = retention) }
    }

    override suspend fun setAutoDeleteExpired(enabled: Boolean) {
        _settings.update { it.copy(autoDeleteExpired = enabled) }
    }
}

