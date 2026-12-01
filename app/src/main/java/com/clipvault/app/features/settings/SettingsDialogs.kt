package com.clipvault.app.features.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.clipvault.app.R
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.PassphraseQualityHelper
import com.clipvault.app.security.PassphraseStrength
import java.util.Arrays

/**
 * Accessible single-choice alert dialog using RadioButton rows with 48dp touch targets.
 */
@Composable
fun <T> RadioOptionDialog(
    title: String,
    options: List<RadioDialogOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEach { option ->
                    val isSelected = option.value == selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .selectable(
                                selected = isSelected,
                                enabled = option.enabled,
                                role = Role.RadioButton,
                                onClick = {
                                    if (option.enabled) {
                                        onSelect(option.value)
                                        onDismiss()
                                    }
                                },
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        RadioButton(
                            selected = isSelected,
                            enabled = option.enabled,
                            onClick = null,
                        )
                        Text(
                            text = option.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (option.enabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun ChangePassphraseDialog(
    onDismiss: () -> Unit,
    onConfirmChange: (current: CharArray, new: CharArray, callback: (CryptoResult<Unit>) -> Unit) -> Unit,
) {
    var currentPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }

    var isCurrentVisible by remember { mutableStateOf(false) }
    var isNewVisible by remember { mutableStateOf(false) }
    var isConfirmVisible by remember { mutableStateOf(false) }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }

    val strength = remember(newPass) {
        val chars = newPass.toCharArray()
        val res = PassphraseQualityHelper.evaluate(chars)
        Arrays.fill(chars, '\u0000')
        res
    }

    AlertDialog(
        onDismissRequest = {
            if (!isProcessing) onDismiss()
        },
        title = {
            Text(stringResource(R.string.settings_vault_change_passphrase_dialog_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = currentPass,
                    onValueChange = {
                        currentPass = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.settings_vault_current_passphrase_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isProcessing,
                    visualTransformation = if (isCurrentVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        IconButton(onClick = { isCurrentVisible = !isCurrentVisible }) {
                            Icon(
                                imageVector = if (isCurrentVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = null,
                            )
                        }
                    },
                )

                OutlinedTextField(
                    value = newPass,
                    onValueChange = {
                        newPass = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.settings_vault_new_passphrase_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isProcessing,
                    visualTransformation = if (isNewVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        IconButton(onClick = { isNewVisible = !isNewVisible }) {
                            Icon(
                                imageVector = if (isNewVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = null,
                            )
                        }
                    },
                )

                if (newPass.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val progress = when (strength.strength) {
                            PassphraseStrength.VERY_WEAK -> 0.2f
                            PassphraseStrength.WEAK -> 0.4f
                            PassphraseStrength.FAIR -> 0.6f
                            PassphraseStrength.GOOD -> 0.8f
                            PassphraseStrength.STRONG -> 1.0f
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        )
                        val labelRes = when (strength.strength) {
                            PassphraseStrength.VERY_WEAK -> R.string.vault_setup_strength_very_weak
                            PassphraseStrength.WEAK -> R.string.vault_setup_strength_weak
                            PassphraseStrength.FAIR -> R.string.vault_setup_strength_fair
                            PassphraseStrength.GOOD -> R.string.vault_setup_strength_good
                            PassphraseStrength.STRONG -> R.string.vault_setup_strength_strong
                        }
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                OutlinedTextField(
                    value = confirmPass,
                    onValueChange = {
                        confirmPass = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.settings_vault_confirm_new_passphrase_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isProcessing,
                    visualTransformation = if (isConfirmVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    trailingIcon = {
                        IconButton(onClick = { isConfirmVisible = !isConfirmVisible }) {
                            Icon(
                                imageVector = if (isConfirmVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = null,
                            )
                        }
                    },
                )

                AnimatedVisibility(visible = errorMessage != null) {
                    errorMessage?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isProcessing && currentPass.isNotEmpty() && newPass.isNotEmpty() && confirmPass.isNotEmpty(),
                onClick = {
                    if (newPass != confirmPass) {
                        errorMessage = "New passphrases do not match"
                        return@TextButton
                    }
                    if (!strength.isAcceptable) {
                        errorMessage = strength.rejectionReason ?: "Passphrase is too weak"
                        return@TextButton
                    }

                    isProcessing = true
                    val currentChars = currentPass.toCharArray()
                    val newChars = newPass.toCharArray()

                    onConfirmChange(currentChars, newChars) { result ->
                        isProcessing = false
                        when (result) {
                            is CryptoResult.Success -> {
                                Arrays.fill(currentChars, '\u0000')
                                Arrays.fill(newChars, '\u0000')
                                onDismiss()
                            }
                            is CryptoResult.Failure -> {
                                Arrays.fill(currentChars, '\u0000')
                                Arrays.fill(newChars, '\u0000')
                                errorMessage = result.message ?: "Failed to change passphrase"
                            }
                        }
                    }
                },
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                } else {
                    Text(stringResource(R.string.action_save))
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isProcessing,
                onClick = onDismiss,
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

