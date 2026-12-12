package com.clipvault.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.DatabaseFailure
import com.clipvault.app.data.local.DatabaseState
import kotlinx.coroutines.delay

/**
 * Gatekeeper composable verifying encrypted database readiness prior to rendering the main shell.
 *
 * UX & Accessibility Invariants:
 * 1. Anti-flicker: Opening states lasting under [delayThresholdMillis] avoid rendering intermediate progress.
 * 2. Plain language: Error states explain the cause without leaking technical stack traces or cipher keys.
 * 3. Safe destructive flow: Database resetting requires explicit two-step user confirmation.
 * 4. 200% font scale and minimum 48dp touch targets on all interactive actions.
 */
@Composable
fun StorageGate(
    state: DatabaseState,
    onRetry: () -> Unit,
    onResetDatabase: () -> Unit,
    modifier: Modifier = Modifier,
    delayThresholdMillis: Long = 400L,
    content: @Composable () -> Unit,
) {
    var showProgress by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        if (state is DatabaseState.Opening) {
            delay(delayThresholdMillis)
            showProgress = true
        } else {
            showProgress = false
        }
    }

    when (state) {
        is DatabaseState.Ready -> {
            content()
        }

        is DatabaseState.Opening -> {
            if (showProgress) {
                StorageProgressScreen(
                    title = stringResource(R.string.storage_preparing_title),
                    description = stringResource(R.string.storage_preparing_desc),
                    modifier = modifier.testTag("storage_gate_opening"),
                )
            } else {
                Box(
                    modifier = modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .testTag("storage_gate_fast_opening"),
                )
            }
        }

        is DatabaseState.Migrating -> {
            StorageProgressScreen(
                title = stringResource(R.string.storage_preparing_title),
                description = stringResource(R.string.storage_preparing_desc),
                modifier = modifier.testTag("storage_gate_migrating"),
            )
        }

        is DatabaseState.Failed -> {
            StorageErrorScreen(
                reason = state.reason,
                onRetry = onRetry,
                onResetDatabase = onResetDatabase,
                modifier = modifier.testTag("storage_gate_failed"),
            )
        }
    }
}

@Composable
fun StorageProgressScreen(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("storage_progress_indicator"),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun StorageErrorScreen(
    reason: DatabaseFailure,
    onRetry: () -> Unit,
    onResetDatabase: () -> Unit,
    modifier: Modifier = Modifier,
    onRestoreFromBackup: (() -> Unit)? = null,
) {
    var showResetDialog by remember { mutableStateOf(false) }

    val reasonText = when (reason) {
        DatabaseFailure.KEY_UNAVAILABLE -> stringResource(R.string.storage_error_key_unavailable)
        DatabaseFailure.KEY_INVALIDATED -> stringResource(R.string.storage_error_key_invalidated)
        DatabaseFailure.WRONG_KEY_OR_CORRUPT -> stringResource(R.string.storage_error_wrong_key_corrupt)
        DatabaseFailure.NATIVE_LIBRARY_FAILED -> stringResource(R.string.storage_error_native_failed)
        DatabaseFailure.MIGRATION_FAILED -> stringResource(R.string.storage_error_migration_failed)
        DatabaseFailure.DISK_FULL -> stringResource(R.string.storage_error_disk_full)
        DatabaseFailure.UNKNOWN -> stringResource(R.string.storage_error_unknown)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .testTag("storage_error_icon"),
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.storage_error_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = reasonText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("storage_retry_button"),
            ) {
                Text(text = stringResource(R.string.storage_action_try_again))
            }

            if ((reason == DatabaseFailure.KEY_INVALIDATED || reason == DatabaseFailure.KEY_UNAVAILABLE) &&
                onRestoreFromBackup != null
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onRestoreFromBackup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("storage_restore_backup_button"),
                ) {
                    Text(text = stringResource(R.string.settings_backup_restore_title))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = { showResetDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("storage_reset_button"),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(text = stringResource(R.string.storage_action_reset_db))
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = {
                Text(text = stringResource(R.string.storage_reset_dialog_title))
            },
            text = {
                Text(text = stringResource(R.string.storage_reset_dialog_message))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetDialog = false
                        onResetDatabase()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("storage_reset_confirm_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = stringResource(R.string.storage_reset_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetDialog = false },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("storage_reset_cancel_button"),
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("storage_reset_dialog"),
        )
    }
}
