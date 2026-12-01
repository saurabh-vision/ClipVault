package com.clipvault.app.features.generator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.GeneratorPreferences
import com.clipvault.app.data.local.GeneratorSettings
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.features.clips.SecureClipboardClearer
import com.clipvault.app.security.PassphraseQualityHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel managing secret generation, ephemeral memory handling, and preference synchronization.
 */
@HiltViewModel
@Suppress("LongParameterList")
class GeneratorViewModel @Inject constructor(
    private val generatorPreferences: GeneratorPreferences,
    private val wordlistRepository: WordlistRepository,
    private val clipboardHelper: ClipboardHelper,
    private val secureClipboardClearer: SecureClipboardClearer,
    private val securityPreferences: SecurityPreferences,
    private val generatorEngine: GeneratorEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GeneratorUiState())
    val uiState: StateFlow<GeneratorUiState> = _uiState.asStateFlow()

    private var activeSecret: GeneratedSecret? = null
    private var cachedWordlist: List<String>? = null

    init {
        viewModelScope.launch {
            _uiState.update { it.copy(isWordlistLoading = true) }
            val wordlistResult = wordlistRepository.getWordlist()
            cachedWordlist = wordlistResult.getOrNull()

            generatorPreferences.settingsFlow.collect { settings ->
                _uiState.update { state ->
                    state.copy(
                        mode = settings.mode,
                        passwordOptions = settings.passwordOptions,
                        passphraseOptions = settings.passphraseOptions,
                        isWordlistLoading = false,
                    )
                }
                generateSecretInternal(settings)
            }
        }
    }

    fun setMode(mode: GeneratorMode) {
        viewModelScope.launch {
            generatorPreferences.setMode(mode)
        }
    }

    fun updatePasswordOptions(options: PasswordOptions) {
        viewModelScope.launch {
            generatorPreferences.updatePasswordOptions(options)
        }
    }

    fun updatePassphraseOptions(options: PassphraseOptions) {
        viewModelScope.launch {
            generatorPreferences.updatePassphraseOptions(options)
        }
    }

    fun toggleAdvanced() {
        _uiState.update { it.copy(showAdvanced = !it.showAdvanced) }
    }

    fun resetToDefaults() {
        viewModelScope.launch {
            generatorPreferences.resetToDefaults()
        }
    }

    fun regenerate() {
        val current = _uiState.value
        generateSecretInternal(
            GeneratorSettings(
                mode = current.mode,
                passwordOptions = current.passwordOptions,
                passphraseOptions = current.passphraseOptions,
            ),
        )
    }

    private fun generateSecretInternal(settings: GeneratorSettings) {
        val previousSecret = activeSecret
        val result = when (settings.mode) {
            GeneratorMode.PASSWORD -> {
                generatorEngine.generatePassword(settings.passwordOptions)
            }
            GeneratorMode.PASSPHRASE -> {
                val words = cachedWordlist
                if (words.isNullOrEmpty()) {
                    Result.failure(GeneratorException(GeneratorValidationError.WordlistUnavailable))
                } else {
                    generatorEngine.generatePassphrase(settings.passphraseOptions, words)
                }
            }
        }

        result.fold(
            onSuccess = { secret ->
                activeSecret = secret
                previousSecret?.wipe()
                val strength = PassphraseQualityHelper.fromEntropy(secret.entropyBits)
                _uiState.update {
                    it.copy(
                        generatedValue = secret.text,
                        entropyBits = secret.entropyBits,
                        strength = strength,
                        validationError = null,
                    )
                }
            },
            onFailure = { throwable ->
                val error = (throwable as? GeneratorException)?.error
                    ?: GeneratorValidationError.CharacterPoolEmpty
                _uiState.update {
                    it.copy(
                        generatedValue = "",
                        entropyBits = 0.0,
                        validationError = error,
                    )
                }
            },
        )
    }

    fun copyToClipboard() {
        val text = _uiState.value.generatedValue
        if (text.isBlank()) return

        clipboardHelper.copy(text = text, isSensitive = true)

        viewModelScope.launch {
            val settings = securityPreferences.securitySettingsFlow.first()
            if (settings.clearDelay != ClearDelay.OFF) {
                val hash = ContentHasher.sha256Hex(ContentHasher.normalize(text))
                secureClipboardClearer.scheduleClear(hash, settings.clearDelay)
                _uiState.update { it.copy(copiedSnackbarDelay = settings.clearDelay) }
            } else {
                _uiState.update { it.copy(copiedSnackbarDelay = ClearDelay.OFF) }
            }
        }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(copiedSnackbarDelay = null) }
    }

    override fun onCleared() {
        super.onCleared()
        activeSecret?.wipe()
        activeSecret = null
        _uiState.update { it.copy(generatedValue = "") }
    }
}
