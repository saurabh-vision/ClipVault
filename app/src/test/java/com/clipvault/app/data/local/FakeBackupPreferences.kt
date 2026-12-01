package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeBackupPreferences(
    initialMetadata: BackupMetadata? = null,
) : BackupPreferences {

    private val _lastBackupInfoFlow = MutableStateFlow(initialMetadata)
    override val lastBackupInfoFlow: Flow<BackupMetadata?> = _lastBackupInfoFlow.asStateFlow()

    override suspend fun recordBackup(timestamp: Long, clipCount: Int, vaultCount: Int) {
        _lastBackupInfoFlow.value = BackupMetadata(timestamp, clipCount, vaultCount)
    }

    override suspend fun clearBackupMetadata() {
        _lastBackupInfoFlow.value = null
    }
}

