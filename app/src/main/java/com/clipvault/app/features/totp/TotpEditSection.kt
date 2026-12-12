package com.clipvault.app.features.totp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.features.vault.SecretTextField
import com.clipvault.app.ui.theme.ClipVaultTheme

/**
 * Typed validation error state for the Vault LOGIN authenticator editor.
 */
sealed interface TotpEditValidationError {
    data class UriParse(val error: OtpAuthError) : TotpEditValidationError
    data class KeyInvalid(val error: TotpError) : TotpEditValidationError
    data object InvalidPeriod : TotpEditValidationError
}

/**
 * Authenticator editor section for Login entries supporting manual Base32 keys,
 * `otpauth://` import, advanced TOTP parameters, and a live test code preview.
 */
@Suppress("LongParameterList", "LongMethod")
@Composable
fun TotpEditSection(
    secretText: String,
    issuer: String,
    algorithm: TotpAlgorithm,
    digits: Int,
    periodText: String,
    importedFromLink: Boolean,
    suggestedTitle: String?,
    currentTitleBlank: Boolean,
    shortSecretWarning: Boolean,
    validationError: TotpEditValidationError?,
    hasExistingAuthenticator: Boolean,
    previewSnapshot: TotpCodeSnapshot?,
    onSecretInputChange: (String) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onApplySuggestedTitle: (String) -> Unit,
    onAlgorithmChange: (TotpAlgorithm) -> Unit,
    onDigitsChange: (Int) -> Unit,
    onPeriodTextChange: (String) -> Unit,
    onResetDefaults: () -> Unit,
    onConfirmRemove: () -> Unit,
    modifier: Modifier = Modifier,
    timeProvider: TimeProvider = SystemTimeProvider(),
) {
    var showAdvanced by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }

    // Keep ticking while section stays visible so preview updates on the second boundary
    val nowMillis by rememberTotpClockMillis(
        timeProvider = timeProvider,
        enabled = previewSnapshot != null,
    )
    val liveSnapshot = remember(previewSnapshot, secretText, algorithm, digits, periodText, nowMillis) {
        if (previewSnapshot == null) {
            null
        } else {
            val period = periodText.toIntOrNull() ?: TotpConstants.DEFAULT_PERIOD_SECONDS
            TotpEngine(timeProvider).generatePreview(
                secretBase32 = secretText,
                config = TotpConfig(algorithm = algorithm, digits = digits, periodSeconds = period),
                timestampMillis = nowMillis,
            ).getOrNull() ?: previewSnapshot
        }
    }

    val errorMessage = validationError?.let { mapTotpErrorToMessage(it) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.totp_section_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        SecretTextField(
            value = secretText,
            onValueChange = onSecretInputChange,
            label = stringResource(R.string.totp_field_secret_or_link),
            supportingText = errorMessage ?: stringResource(R.string.totp_field_secret_placeholder),
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (shortSecretWarning) {
            Text(
                text = stringResource(R.string.totp_warning_short_secret),
                style = MaterialTheme.typography.bodySmall,
                color = ClipVaultTheme.colors.warning,
            )
        }

        if (importedFromLink) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.totp_imported_from_link),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (issuer.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.totp_issuer_label, issuer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    if (currentTitleBlank && !suggestedTitle.isNullOrBlank()) {
                        TextButton(
                            onClick = { onApplySuggestedTitle(suggestedTitle) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(text = stringResource(R.string.totp_offer_fill_title, suggestedTitle))
                        }
                    }
                }
            }
        } else if (issuer.isNotBlank()) {
            Text(
                text = stringResource(R.string.totp_issuer_label, issuer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onPasteFromClipboard,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.totp_action_paste_clipboard))
            }

            TextButton(
                onClick = { showAdvanced = !showAdvanced },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.totp_advanced_toggle))
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        AnimatedVisibility(visible = showAdvanced) {
            TotpAdvancedOptions(
                algorithm = algorithm,
                digits = digits,
                periodText = periodText,
                periodError = validationError is TotpEditValidationError.InvalidPeriod ||
                    (validationError as? TotpEditValidationError.KeyInvalid)?.error == TotpError.UNSUPPORTED_PERIOD,
                onAlgorithmChange = onAlgorithmChange,
                onDigitsChange = onDigitsChange,
                onPeriodTextChange = onPeriodTextChange,
                onResetDefaults = onResetDefaults,
            )
        }

        if (liveSnapshot != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.totp_test_preview_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatTotpCode(liveSnapshot.code, groupDigits = true),
                            style = ClipVaultTheme.codeTextStyle,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(R.string.totp_seconds_remaining_short, liveSnapshot.secondsRemaining),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (liveSnapshot.isExpiringSoon) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
        }

        if (hasExistingAuthenticator || secretText.isNotBlank()) {
            TextButton(
                onClick = { showRemoveConfirm = true },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.totp_action_remove),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text(stringResource(R.string.totp_remove_dialog_title)) },
            text = { Text(stringResource(R.string.totp_remove_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveConfirm = false
                        onConfirmRemove()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.totp_action_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TotpAdvancedOptions(
    algorithm: TotpAlgorithm,
    digits: Int,
    periodText: String,
    periodError: Boolean,
    onAlgorithmChange: (TotpAlgorithm) -> Unit,
    onDigitsChange: (Int) -> Unit,
    onPeriodTextChange: (String) -> Unit,
    onResetDefaults: () -> Unit,
) {
    var algorithmExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExposedDropdownMenuBox(
                expanded = algorithmExpanded,
                onExpandedChange = { algorithmExpanded = it },
            ) {
                OutlinedTextField(
                    value = algorithm.displayLabel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.totp_algorithm_label)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = algorithmExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(
                    expanded = algorithmExpanded,
                    onDismissRequest = { algorithmExpanded = false },
                ) {
                    TotpAlgorithm.entries.forEach { entry ->
                        DropdownMenuItem(
                            text = { Text(entry.displayLabel) },
                            onClick = {
                                algorithmExpanded = false
                                onAlgorithmChange(entry)
                            },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.totp_digits_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(6, 7, 8).forEach { count ->
                        FilterChip(
                            selected = digits == count,
                            onClick = { onDigitsChange(count) },
                            label = { Text(count.toString()) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = periodText,
                onValueChange = { next ->
                    if (next.length <= 4 && next.all { it.isDigit() }) {
                        onPeriodTextChange(next)
                    }
                },
                label = { Text(stringResource(R.string.totp_period_label)) },
                supportingText = {
                    Text(
                        text = stringResource(
                            if (periodError) {
                                R.string.totp_error_unsupported_period
                            } else {
                                R.string.totp_period_hint
                            },
                        ),
                    )
                },
                isError = periodError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            TextButton(
                onClick = onResetDefaults,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(R.string.totp_reset_defaults))
            }
        }
    }
}

@Composable
private fun mapTotpErrorToMessage(error: TotpEditValidationError): String = when (error) {
    is TotpEditValidationError.InvalidPeriod -> stringResource(R.string.totp_error_unsupported_period)
    is TotpEditValidationError.KeyInvalid -> when (error.error) {
        TotpError.EMPTY_SECRET -> stringResource(R.string.totp_error_invalid_base32)
        TotpError.INVALID_BASE32 -> stringResource(R.string.totp_error_invalid_base32)
        TotpError.SECRET_TOO_SHORT -> stringResource(R.string.totp_error_secret_too_short)
        TotpError.SECRET_TOO_LONG -> stringResource(R.string.totp_error_secret_too_long)
        TotpError.UNSUPPORTED_DIGITS -> stringResource(R.string.totp_error_unsupported_digits)
        TotpError.UNSUPPORTED_PERIOD -> stringResource(R.string.totp_error_unsupported_period)
        TotpError.SECRET_WIPED, TotpError.INVALID_TIME -> stringResource(R.string.totp_error_invalid_base32)
    }
    is TotpEditValidationError.UriParse -> when (error.error) {
        OtpAuthError.NOT_SUPPORTED_HOTP -> stringResource(R.string.totp_error_hotp_unsupported)
        OtpAuthError.NOT_SUPPORTED_YET -> stringResource(R.string.totp_error_migration_not_supported_yet)
        OtpAuthError.NOT_OTPAUTH -> stringResource(R.string.totp_error_not_otpauth)
        OtpAuthError.MISSING_SECRET -> stringResource(R.string.totp_error_missing_secret)
        OtpAuthError.DUPLICATE_SECRET -> stringResource(R.string.totp_error_duplicate_secret)
        OtpAuthError.SECRET_TOO_SHORT -> stringResource(R.string.totp_error_secret_too_short)
        OtpAuthError.SECRET_TOO_LONG -> stringResource(R.string.totp_error_secret_too_long)
        OtpAuthError.INVALID_SECRET -> stringResource(R.string.totp_error_invalid_base32)
        OtpAuthError.TOO_LONG -> stringResource(R.string.totp_error_too_long)
        OtpAuthError.TOO_MANY_PARAMS -> stringResource(R.string.totp_error_too_many_params)
        OtpAuthError.UNSUPPORTED_ALGORITHM -> stringResource(R.string.totp_error_unsupported_algorithm)
        OtpAuthError.UNSUPPORTED_DIGITS -> stringResource(R.string.totp_error_unsupported_digits)
        OtpAuthError.UNSUPPORTED_PERIOD -> stringResource(R.string.totp_error_unsupported_period)
        OtpAuthError.EMPTY, OtpAuthError.INVALID_FORMAT -> stringResource(R.string.totp_error_invalid_uri)
    }
}

