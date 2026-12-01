package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeSecurityPreferences(
    initialSettings: SecuritySettings = SecuritySettings(),
    initialPendingClear: PendingClearRecord? = null,
) : SecurityPreferences {

    private val _settings = MutableStateFlow(initialSettings)
    override val securitySettingsFlow: Flow<SecuritySettings> = _settings.asStateFlow()

    private val _pendingClear = MutableStateFlow(initialPendingClear)
    override val pendingClearFlow: Flow<PendingClearRecord?> = _pendingClear.asStateFlow()

    override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        _settings.value = _settings.value.copy(autoLockTimeout = timeout)
    }

    override suspend fun setLockOnScreenOff(enabled: Boolean) {
        _settings.value = _settings.value.copy(lockOnScreenOff = enabled)
    }

    override suspend fun setBlockScreenshotsGlobally(enabled: Boolean) {
        _settings.value = _settings.value.copy(blockScreenshotsGlobally = enabled)
    }

    override suspend fun setClearDelay(delay: ClearDelay) {
        _settings.value = _settings.value.copy(clearDelay = delay)
    }

    override suspend fun setClearOnLock(enabled: Boolean) {
        _settings.value = _settings.value.copy(clearOnLock = enabled)
    }

    override suspend fun setApplyToSensitiveClips(enabled: Boolean) {
        _settings.value = _settings.value.copy(applyToSensitiveClips = enabled)
    }

    override suspend fun setHideCodesUntilTapped(enabled: Boolean) {
        _settings.value = _settings.value.copy(hideCodesUntilTapped = enabled)
    }

    override suspend fun setGroupCodeDigits(enabled: Boolean) {
        _settings.value = _settings.value.copy(groupCodeDigits = enabled)
    }

    override suspend fun setShowTimeWarning(enabled: Boolean) {
        _settings.value = _settings.value.copy(showTimeWarning = enabled)
    }

    override suspend fun setPendingClear(record: PendingClearRecord?) {
        _pendingClear.value = record
    }

    override suspend fun clearPendingClear() {
        _pendingClear.value = null
    }
}
