package com.clipvault.app.data.local

import com.clipvault.app.features.generator.GeneratorMode
import com.clipvault.app.features.generator.PassphraseOptions
import com.clipvault.app.features.generator.PasswordOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeGeneratorPreferences(
    initialSettings: GeneratorSettings = GeneratorSettings(),
) : GeneratorPreferences {

    private val _settingsFlow = MutableStateFlow(initialSettings)
    override val settingsFlow: Flow<GeneratorSettings> = _settingsFlow.asStateFlow()

    override suspend fun setMode(mode: GeneratorMode) {
        _settingsFlow.update { it.copy(mode = mode) }
    }

    override suspend fun updatePasswordOptions(options: PasswordOptions) {
        _settingsFlow.update { it.copy(passwordOptions = options) }
    }

    override suspend fun updatePassphraseOptions(options: PassphraseOptions) {
        _settingsFlow.update { it.copy(passphraseOptions = options) }
    }

    override suspend fun resetToDefaults() {
        _settingsFlow.value = GeneratorSettings()
    }
}

