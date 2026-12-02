package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeKeyboardPreferences(
    initialSettings: KeyboardSettings = KeyboardSettings(),
) : KeyboardPreferences {

    private val _settings = MutableStateFlow(initialSettings)
    override val keyboardSettingsFlow: Flow<KeyboardSettings> = _settings.asStateFlow()

    override suspend fun setKeyboardMode(mode: KeyboardMode) {
        _settings.value = _settings.value.copy(mode = mode)
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(hapticsEnabled = enabled)
    }

    override suspend fun setSoundEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(soundEnabled = enabled)
    }

    override suspend fun setKeyPreviewsEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(keyPreviewsEnabled = enabled)
    }

    override suspend fun setAutoCapitalizeEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(autoCapitalizeEnabled = enabled)
    }

    override suspend fun setNumberRowEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(numberRowEnabled = enabled)
    }

    override suspend fun setDoubleSpacePeriodEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(doubleSpacePeriodEnabled = enabled)
    }

    override suspend fun setKeyHeight(height: KeyHeight) {
        _settings.value = _settings.value.copy(keyHeight = height)
    }
}
