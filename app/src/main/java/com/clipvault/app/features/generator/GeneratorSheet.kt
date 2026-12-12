package com.clipvault.app.features.generator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.security.PassphraseQualityHelper
import com.clipvault.app.security.PassphraseStrength
import com.clipvault.app.ui.components.StrengthMeter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * UI State for the modal generator bottom sheet.
 */
data class GeneratorSheetUiState(
    val mode: GeneratorMode = GeneratorMode.PASSWORD,
    val passwordOptions: PasswordOptions = PasswordOptions(),
    val passphraseOptions: PassphraseOptions = PassphraseOptions(),
    val generatedValue: String = "",
    val entropyBits: Double = 0.0,
    val strength: PassphraseStrength = PassphraseStrength.VERY_WEAK,
    val validationError: GeneratorValidationError? = null,
    val isLoading: Boolean = false,
)

/**
 * ViewModel managing secret generation lifecycle inside [GeneratorSheet].
 */
@HiltViewModel
class GeneratorSheetViewModel @Inject constructor(
    private val generatorEngine: GeneratorEngine,
    private val wordlistRepository: WordlistRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GeneratorSheetUiState())
    val uiState: StateFlow<GeneratorSheetUiState> = _uiState.asStateFlow()

    private var activeSecret: GeneratedSecret? = null
    private var cachedWordlist: List<String>? = null
    private var isInitialized = false

    fun initSheet(initialMode: GeneratorMode, initialWordCount: Int) {
        if (isInitialized) return
        isInitialized = true

        val initialPassphraseOptions = PassphraseOptions(wordCount = initialWordCount)
        _uiState.update {
            it.copy(
                mode = initialMode,
                passphraseOptions = initialPassphraseOptions,
                isLoading = true,
            )
        }

        viewModelScope.launch {
            val wordlistResult = wordlistRepository.getWordlist()
            cachedWordlist = wordlistResult.getOrNull()
            _uiState.update { it.copy(isLoading = false) }
            generateSecretInternal()
        }
    }

    fun updatePasswordOptions(options: PasswordOptions) {
        _uiState.update { it.copy(passwordOptions = options) }
        generateSecretInternal()
    }

    fun updatePassphraseOptions(options: PassphraseOptions) {
        _uiState.update { it.copy(passphraseOptions = options) }
        generateSecretInternal()
    }

    fun regenerate() {
        generateSecretInternal()
    }

    private fun generateSecretInternal() {
        val state = _uiState.value
        val previous = activeSecret
        val result = when (state.mode) {
            GeneratorMode.PASSWORD -> generatorEngine.generatePassword(state.passwordOptions)
            GeneratorMode.PASSPHRASE -> {
                val words = cachedWordlist
                if (words.isNullOrEmpty()) {
                    Result.failure(GeneratorException(GeneratorValidationError.WordlistUnavailable))
                } else {
                    generatorEngine.generatePassphrase(state.passphraseOptions, words)
                }
            }
        }

        result.fold(
            onSuccess = { secret ->
                activeSecret = secret
                previous?.wipe()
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

    fun wipeSecret() {
        activeSecret?.wipe()
        activeSecret = null
        _uiState.update { it.copy(generatedValue = "") }
    }

    override fun onCleared() {
        super.onCleared()
        wipeSecret()
    }
}

/**
 * Reusable modal bottom sheet for generating secrets in-place (e.g. from Vault forms).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GeneratorSheet(
    onDismissRequest: () -> Unit,
    onSecretSelected: (String) -> Unit,
    initialMode: GeneratorMode = GeneratorMode.PASSWORD,
    initialWordCount: Int = PassphraseOptions.DEFAULT_WORDS,
    modifier: Modifier = Modifier,
    viewModel: GeneratorSheetViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(initialMode, initialWordCount) {
        viewModel.initSheet(initialMode, initialWordCount)
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.wipeSecret()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val title = if (uiState.mode == GeneratorMode.PASSWORD) {
                    stringResource(R.string.generator_sheet_title)
                } else {
                    stringResource(R.string.generator_sheet_passphrase_title)
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onDismissRequest) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        } else if (uiState.validationError != null) {
                            Text(
                                text = stringResource(R.string.generator_error_no_charsets),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            val annotated = formatSecretText(
                                text = uiState.generatedValue,
                                isPassphrase = uiState.mode == GeneratorMode.PASSPHRASE,
                            )
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        IconButton(
                            onClick = viewModel::regenerate,
                            enabled = !uiState.isLoading,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.generator_action_regenerate),
                            )
                        }
                    }
                }
            }

            StrengthMeter(
                strength = uiState.strength,
                entropyBits = if (uiState.validationError == null) uiState.entropyBits else null,
            )

            if (uiState.mode == GeneratorMode.PASSWORD) {
                val opts = uiState.passwordOptions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.generator_length_label, opts.length),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (opts.length > PasswordOptions.MIN_LENGTH) {
                                    viewModel.updatePasswordOptions(opts.copy(length = opts.length - 1))
                                }
                            },
                            enabled = opts.length > PasswordOptions.MIN_LENGTH,
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = null)
                        }
                        IconButton(
                            onClick = {
                                if (opts.length < PasswordOptions.MAX_LENGTH) {
                                    viewModel.updatePasswordOptions(opts.copy(length = opts.length + 1))
                                }
                            },
                            enabled = opts.length < PasswordOptions.MAX_LENGTH,
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                        }
                    }
                }

                Slider(
                    value = opts.length.toFloat(),
                    onValueChange = { viewModel.updatePasswordOptions(opts.copy(length = it.roundToInt())) },
                    valueRange = PasswordOptions.MIN_LENGTH.toFloat()..PasswordOptions.MAX_LENGTH.toFloat(),
                    modifier = Modifier.fillMaxWidth(),
                )

                OptionSwitchRow(
                    label = stringResource(R.string.generator_option_uppercase),
                    checked = opts.includeUppercase,
                    onCheckedChange = { viewModel.updatePasswordOptions(opts.copy(includeUppercase = it)) },
                )
                OptionSwitchRow(
                    label = stringResource(R.string.generator_option_lowercase),
                    checked = opts.includeLowercase,
                    onCheckedChange = { viewModel.updatePasswordOptions(opts.copy(includeLowercase = it)) },
                )
                OptionSwitchRow(
                    label = stringResource(R.string.generator_option_digits),
                    checked = opts.includeDigits,
                    onCheckedChange = { viewModel.updatePasswordOptions(opts.copy(includeDigits = it)) },
                )
                OptionSwitchRow(
                    label = stringResource(R.string.generator_option_symbols),
                    checked = opts.includeSymbols,
                    onCheckedChange = { viewModel.updatePasswordOptions(opts.copy(includeSymbols = it)) },
                )
            } else {
                val opts = uiState.passphraseOptions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.generator_passphrase_words, opts.wordCount),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (opts.wordCount > PassphraseOptions.MIN_WORDS) {
                                    viewModel.updatePassphraseOptions(opts.copy(wordCount = opts.wordCount - 1))
                                }
                            },
                            enabled = opts.wordCount > PassphraseOptions.MIN_WORDS,
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = null)
                        }
                        IconButton(
                            onClick = {
                                if (opts.wordCount < PassphraseOptions.MAX_WORDS) {
                                    viewModel.updatePassphraseOptions(opts.copy(wordCount = opts.wordCount + 1))
                                }
                            },
                            enabled = opts.wordCount < PassphraseOptions.MAX_WORDS,
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                        }
                    }
                }

                Slider(
                    value = opts.wordCount.toFloat(),
                    onValueChange = { viewModel.updatePassphraseOptions(opts.copy(wordCount = it.roundToInt())) },
                    valueRange = PassphraseOptions.MIN_WORDS.toFloat()..PassphraseOptions.MAX_WORDS.toFloat(),
                    steps = PassphraseOptions.MAX_WORDS - PassphraseOptions.MIN_WORDS - 1,
                    modifier = Modifier.fillMaxWidth(),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PassphraseSeparator.entries.forEach { sep ->
                        val label = when (sep) {
                            PassphraseSeparator.HYPHEN ->
                                stringResource(R.string.generator_passphrase_sep_hyphen)
                            PassphraseSeparator.PERIOD ->
                                stringResource(R.string.generator_passphrase_sep_period)
                            PassphraseSeparator.UNDERSCORE ->
                                stringResource(R.string.generator_passphrase_sep_underscore)
                            PassphraseSeparator.SPACE ->
                                stringResource(R.string.generator_passphrase_sep_space)
                            PassphraseSeparator.NONE ->
                                stringResource(R.string.generator_passphrase_sep_none)
                        }
                        FilterChip(
                            selected = opts.separator == sep,
                            onClick = {
                                viewModel.updatePassphraseOptions(opts.copy(separator = sep))
                            },
                            label = { Text(label) },
                        )
                    }
                }

                OptionSwitchRow(
                    label = stringResource(R.string.generator_passphrase_capitalize),
                    checked = opts.capitalize,
                    onCheckedChange = { viewModel.updatePassphraseOptions(opts.copy(capitalize = it)) },
                )

                OptionSwitchRow(
                    label = stringResource(R.string.generator_passphrase_include_number),
                    checked = opts.includeNumber,
                    onCheckedChange = { viewModel.updatePassphraseOptions(opts.copy(includeNumber = it)) },
                )
            }

            Button(
                onClick = {
                    val value = uiState.generatedValue
                    if (value.isNotBlank() && uiState.validationError == null) {
                        onSecretSelected(value)
                        viewModel.wipeSecret()
                        onDismissRequest()
                    }
                },
                enabled = uiState.generatedValue.isNotBlank() && uiState.validationError == null && !uiState.isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                val actionLabel = if (uiState.mode == GeneratorMode.PASSWORD) {
                    stringResource(R.string.generator_action_use_password)
                } else {
                    stringResource(R.string.generator_action_use_passphrase)
                }
                Text(actionLabel)
            }
        }
    }
}

