package com.clipvault.app.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clipvault.app.R
import com.clipvault.app.ui.theme.ClipVaultTheme

private enum class ClearAllStep {
    OVERVIEW,
    FINAL_CONFIRM,
}

/**
 * Two-step destructive confirmation dialog for wiping all local ClipVault data.
 */
@Composable
fun ClearAllDataDialog(
    isClearing: Boolean,
    onCreateBackupFirst: () -> Unit,
    onConfirmClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ClipVaultTheme.spacing
    var step by remember { mutableStateOf(ClearAllStep.OVERVIEW) }
    var confirmInput by remember { mutableStateOf("") }

    if (step == ClearAllStep.OVERVIEW) {
        AlertDialog(
            onDismissRequest = { if (!isClearing) onDismiss() },
            title = { Text(stringResource(R.string.settings_clear_all_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Text(
                        text = stringResource(R.string.settings_clear_all_dialog_message),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onCreateBackupFirst()
                        },
                        enabled = !isClearing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.settings_clear_all_backup_first))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmInput = ""
                        step = ClearAllStep.FINAL_CONFIRM
                    },
                    enabled = !isClearing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_clear_all_continue))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isClearing,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    } else {
        val isWordConfirmed = ClearAllConfirmationValidator.isConfirmed(confirmInput)
        AlertDialog(
            onDismissRequest = { if (!isClearing) onDismiss() },
            title = { Text(stringResource(R.string.settings_clear_all_final_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Text(
                        text = stringResource(
                            R.string.settings_clear_all_final_message,
                            ClearAllConfirmationValidator.REQUIRED_WORD,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = confirmInput,
                        onValueChange = { confirmInput = it },
                        placeholder = {
                            Text(
                                stringResource(
                                    R.string.settings_clear_all_type_hint,
                                    ClearAllConfirmationValidator.REQUIRED_WORD,
                                ),
                            )
                        },
                        singleLine = true,
                        enabled = !isClearing,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmClearAll,
                    enabled = isWordConfirmed && !isClearing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_clear_all_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isClearing,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
