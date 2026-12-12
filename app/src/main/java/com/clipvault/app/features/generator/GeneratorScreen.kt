package com.clipvault.app.features.generator

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.ui.components.ClipVaultTopBar
import com.clipvault.app.ui.components.StrengthMeter
import kotlin.math.roundToInt

/**
 * Screen providing offline, unbiased cryptographic password and passphrase generation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeneratorScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GeneratorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val copiedDelay = uiState.copiedSnackbarDelay
    val copyFeedbackTemplate = stringResource(R.string.vault_toast_copied)
    LaunchedEffect(copiedDelay) {
        if (copiedDelay != null) {
            val message = when (copiedDelay) {
                ClearDelay.OFF -> copyFeedbackTemplate
                ClearDelay.SEC_15 -> "$copyFeedbackTemplate. Clipboard clears in 15s"
                ClearDelay.SEC_30 -> "$copyFeedbackTemplate. Clipboard clears in 30s"
                ClearDelay.SEC_60 -> "$copyFeedbackTemplate. Clipboard clears in 60s"
                ClearDelay.MIN_2 -> "$copyFeedbackTemplate. Clipboard clears in 2 min"
            }
            snackbarHostState.showSnackbar(message)
            viewModel.dismissSnackbar()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ClipVaultTopBar(
                title = stringResource(R.string.title_generator),
                onBackClick = onBackClick,
                actions = {
                    IconButton(
                        onClick = viewModel::resetToDefaults,
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = stringResource(R.string.generator_action_reset_defaults),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            TabRow(
                selectedTabIndex = uiState.mode.ordinal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Tab(
                    selected = uiState.mode == GeneratorMode.PASSWORD,
                    onClick = { viewModel.setMode(GeneratorMode.PASSWORD) },
                    text = { Text(stringResource(R.string.generator_mode_password)) },
                )
                Tab(
                    selected = uiState.mode == GeneratorMode.PASSPHRASE,
                    onClick = { viewModel.setMode(GeneratorMode.PASSPHRASE) },
                    text = { Text(stringResource(R.string.generator_mode_passphrase)) },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SecretOutputCard(
                    secret = uiState.generatedValue,
                    isPassphrase = uiState.mode == GeneratorMode.PASSPHRASE,
                    validationError = uiState.validationError,
                    isLoading = uiState.isWordlistLoading,
                    onRegenerate = viewModel::regenerate,
                    onCopy = viewModel::copyToClipboard,
                )

                StrengthMeter(
                    strength = uiState.strength,
                    entropyBits = if (uiState.validationError == null) uiState.entropyBits else null,
                )

                when (uiState.mode) {
                    GeneratorMode.PASSWORD -> {
                        PasswordControls(
                            options = uiState.passwordOptions,
                            showAdvanced = uiState.showAdvanced,
                            onOptionsChange = viewModel::updatePasswordOptions,
                            onToggleAdvanced = viewModel::toggleAdvanced,
                        )
                    }
                    GeneratorMode.PASSPHRASE -> {
                        PassphraseControls(
                            options = uiState.passphraseOptions,
                            onOptionsChange = viewModel::updatePassphraseOptions,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SecretOutputCard(
    secret: String,
    isPassphrase: Boolean,
    validationError: GeneratorValidationError?,
    isLoading: Boolean,
    onRegenerate: () -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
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
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                } else if (validationError != null) {
                    val errorMsg = when (validationError) {
                        is GeneratorValidationError.NoCharacterSetsEnabled ->
                            stringResource(R.string.generator_error_no_charsets)
                        is GeneratorValidationError.LengthTooShortForMinimums ->
                            stringResource(R.string.generator_error_length_too_short, validationError.minRequired)
                        is GeneratorValidationError.CharacterPoolEmpty ->
                            stringResource(R.string.generator_error_pool_empty)
                        is GeneratorValidationError.WordlistUnavailable ->
                            stringResource(R.string.generator_error_wordlist_failed)
                        is GeneratorValidationError.LengthOutOfRange ->
                            stringResource(R.string.generator_error_length_too_short, validationError.min)
                        is GeneratorValidationError.WordCountOutOfRange ->
                            stringResource(R.string.generator_error_wordlist_failed)
                    }
                    Text(
                        text = errorMsg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    val readCharsLabel = stringResource(R.string.generator_action_read_characters)
                    val annotatedSecret = formatSecretText(secret, isPassphrase)

                    Text(
                        text = annotatedSecret,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = secret
                                customActions = listOf(
                                    CustomAccessibilityAction(readCharsLabel) {
                                        true
                                    },
                                )
                            },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onRegenerate,
                    enabled = !isLoading,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.generator_action_regenerate),
                    )
                }

                Button(
                    onClick = onCopy,
                    enabled = secret.isNotBlank() && validationError == null && !isLoading,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val copyLabel = if (isPassphrase) {
                        stringResource(R.string.generator_action_copy_passphrase)
                    } else {
                        stringResource(R.string.generator_action_copy)
                    }
                    Text(copyLabel)
                }
            }
        }
    }
}

@Composable
fun formatSecretText(text: String, isPassphrase: Boolean): AnnotatedString {
    if (isPassphrase) {
        return AnnotatedString(text)
    }
    val digitColor = MaterialTheme.colorScheme.primary
    val symbolColor = MaterialTheme.colorScheme.tertiary
    val letterColor = MaterialTheme.colorScheme.onSurface

    return buildAnnotatedString {
        for (char in text) {
            val color = when {
                char.isDigit() -> digitColor
                !char.isLetterOrDigit() -> symbolColor
                else -> letterColor
            }
            withStyle(SpanStyle(color = color)) {
                append(char)
            }
        }
    }
}

@Composable
fun PasswordControls(
    options: PasswordOptions,
    showAdvanced: Boolean,
    onOptionsChange: (PasswordOptions) -> Unit,
    onToggleAdvanced: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.generator_length_label, options.length),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (options.length > PasswordOptions.MIN_LENGTH) {
                            onOptionsChange(options.copy(length = options.length - 1))
                        }
                    },
                    enabled = options.length > PasswordOptions.MIN_LENGTH,
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = stringResource(R.string.generator_action_decrease_length),
                    )
                }
                IconButton(
                    onClick = {
                        if (options.length < PasswordOptions.MAX_LENGTH) {
                            onOptionsChange(options.copy(length = options.length + 1))
                        }
                    },
                    enabled = options.length < PasswordOptions.MAX_LENGTH,
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.generator_action_increase_length),
                    )
                }
            }
        }

        Slider(
            value = options.length.toFloat(),
            onValueChange = { onOptionsChange(options.copy(length = it.roundToInt())) },
            valueRange = PasswordOptions.MIN_LENGTH.toFloat()..PasswordOptions.MAX_LENGTH.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )

        OptionSwitchRow(
            label = stringResource(R.string.generator_option_uppercase),
            checked = options.includeUppercase,
            onCheckedChange = { onOptionsChange(options.copy(includeUppercase = it)) },
        )

        OptionSwitchRow(
            label = stringResource(R.string.generator_option_lowercase),
            checked = options.includeLowercase,
            onCheckedChange = { onOptionsChange(options.copy(includeLowercase = it)) },
        )

        OptionSwitchRow(
            label = stringResource(R.string.generator_option_digits),
            checked = options.includeDigits,
            onCheckedChange = { onOptionsChange(options.copy(includeDigits = it)) },
        )

        OptionSwitchRow(
            label = stringResource(R.string.generator_option_symbols),
            checked = options.includeSymbols,
            onCheckedChange = { onOptionsChange(options.copy(includeSymbols = it)) },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.generator_option_advanced),
                style = MaterialTheme.typography.titleSmall,
            )
            IconButton(onClick = onToggleAdvanced) {
                Icon(
                    imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.generator_option_advanced),
                )
            }
        }

        AnimatedVisibility(visible = showAdvanced) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OptionSwitchRow(
                    label = stringResource(R.string.generator_option_exclude_ambiguous),
                    checked = options.excludeAmbiguous,
                    onCheckedChange = { onOptionsChange(options.copy(excludeAmbiguous = it)) },
                )

                OptionSwitchRow(
                    label = stringResource(R.string.generator_option_exclude_similar_symbols),
                    checked = options.excludeSimilarSymbols,
                    onCheckedChange = { onOptionsChange(options.copy(excludeSimilarSymbols = it)) },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.generator_option_min_digits, options.minDigits),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (options.minDigits > 0) {
                                    onOptionsChange(options.copy(minDigits = options.minDigits - 1))
                                }
                            },
                            enabled = options.minDigits > 0,
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = null)
                        }
                        IconButton(
                            onClick = {
                                if (options.minDigits < 10) {
                                    onOptionsChange(options.copy(minDigits = options.minDigits + 1))
                                }
                            },
                            enabled = options.minDigits < 10,
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.generator_option_min_symbols, options.minSymbols),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (options.minSymbols > 0) {
                                    onOptionsChange(options.copy(minSymbols = options.minSymbols - 1))
                                }
                            },
                            enabled = options.minSymbols > 0,
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = null)
                        }
                        IconButton(
                            onClick = {
                                if (options.minSymbols < 10) {
                                    onOptionsChange(options.copy(minSymbols = options.minSymbols + 1))
                                }
                            },
                            enabled = options.minSymbols < 10,
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                        }
                    }
                }

                OutlinedTextField(
                    value = options.customExcluded,
                    onValueChange = { onOptionsChange(options.copy(customExcluded = it)) },
                    label = { Text(stringResource(R.string.generator_option_custom_excluded)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PassphraseControls(
    options: PassphraseOptions,
    onOptionsChange: (PassphraseOptions) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.generator_passphrase_words, options.wordCount),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (options.wordCount > PassphraseOptions.MIN_WORDS) {
                            onOptionsChange(options.copy(wordCount = options.wordCount - 1))
                        }
                    },
                    enabled = options.wordCount > PassphraseOptions.MIN_WORDS,
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = null,
                    )
                }
                IconButton(
                    onClick = {
                        if (options.wordCount < PassphraseOptions.MAX_WORDS) {
                            onOptionsChange(options.copy(wordCount = options.wordCount + 1))
                        }
                    },
                    enabled = options.wordCount < PassphraseOptions.MAX_WORDS,
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                    )
                }
            }
        }

        Slider(
            value = options.wordCount.toFloat(),
            onValueChange = { onOptionsChange(options.copy(wordCount = it.roundToInt())) },
            valueRange = PassphraseOptions.MIN_WORDS.toFloat()..PassphraseOptions.MAX_WORDS.toFloat(),
            steps = PassphraseOptions.MAX_WORDS - PassphraseOptions.MIN_WORDS - 1,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = stringResource(R.string.generator_passphrase_separator),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp),
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            PassphraseSeparator.entries.forEach { sep ->
                val label = when (sep) {
                    PassphraseSeparator.HYPHEN -> stringResource(R.string.generator_passphrase_sep_hyphen)
                    PassphraseSeparator.PERIOD -> stringResource(R.string.generator_passphrase_sep_period)
                    PassphraseSeparator.UNDERSCORE -> stringResource(R.string.generator_passphrase_sep_underscore)
                    PassphraseSeparator.SPACE -> stringResource(R.string.generator_passphrase_sep_space)
                    PassphraseSeparator.NONE -> stringResource(R.string.generator_passphrase_sep_none)
                }
                FilterChip(
                    selected = options.separator == sep,
                    onClick = { onOptionsChange(options.copy(separator = sep)) },
                    label = { Text(label) },
                )
            }
        }

        OptionSwitchRow(
            label = stringResource(R.string.generator_passphrase_capitalize),
            checked = options.capitalize,
            onCheckedChange = { onOptionsChange(options.copy(capitalize = it)) },
        )

        OptionSwitchRow(
            label = stringResource(R.string.generator_passphrase_include_number),
            checked = options.includeNumber,
            onCheckedChange = { onOptionsChange(options.copy(includeNumber = it)) },
        )
    }
}

@Composable
fun OptionSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
