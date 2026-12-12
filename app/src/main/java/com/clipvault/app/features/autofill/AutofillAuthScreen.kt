package com.clipvault.app.features.autofill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.vault.VaultEntrySummary

/**
 * Screen state for [AutofillAuthActivity].
 */
sealed class AutofillScreenState {
    data object Unlock : AutofillScreenState()
    data class Chooser(val matches: List<AutofillMatchResult>) : AutofillScreenState()
    data class Search(val query: String, val results: List<VaultEntrySummary>) : AutofillScreenState()
    data class SaveConfirm(
        val title: String,
        val username: String,
        val password: String,
        val existingTitle: String?,
        val isUpdateSelected: Boolean,
        val isAlreadySaved: Boolean,
    ) : AutofillScreenState()
    data class Error(val message: String) : AutofillScreenState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutofillChooserDialog(
    matches: List<AutofillMatchResult>,
    onSelectMatch: (Long) -> Unit,
    onSearchClick: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(stringResource(R.string.autofill_chooser_title))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(matches, key = { it.entryId }) { match ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMatch(match.entryId) },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            ),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = match.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = match.maskedUsername,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onSearchClick,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(imageVector = Icons.Default.Search, contentDescription = null)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.autofill_search_title))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutofillSearchScreen(
    query: String,
    results: List<VaultEntrySummary>,
    onQueryChange: (String) -> Unit,
    onSelectEntry: (Long) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.autofill_search_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_cancel),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.autofill_search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (results.isEmpty()) {
                Text(
                    text = stringResource(R.string.autofill_no_matches_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(results, key = { it.id }) { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectEntry(item.id) },
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                item.subtitle?.let { sub ->
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PhishingWarningDialog(
    savedIdentity: String,
    currentIdentity: String,
    isApp: Boolean,
    onConfirmFill: (linkApp: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var linkAppChecked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(36.dp),
            )
        },
        title = {
            Text(
                text = stringResource(R.string.autofill_mismatch_warning_title),
                color = MaterialTheme.colorScheme.error,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(
                        R.string.autofill_mismatch_warning_body,
                        savedIdentity,
                        currentIdentity,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (isApp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { linkAppChecked = !linkAppChecked },
                    ) {
                        Checkbox(
                            checked = linkAppChecked,
                            onCheckedChange = { linkAppChecked = it },
                        )
                        Text(
                            text = stringResource(R.string.autofill_link_app_checkbox, currentIdentity),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmFill(linkAppChecked) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.autofill_mismatch_fill_anyway))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.autofill_mismatch_cancel))
            }
        },
    )
}

@Suppress("LongParameterList")
@Composable
fun AutofillSaveConfirmDialog(
    state: AutofillScreenState.SaveConfirm,
    onTitleChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onToggleUpdateChoice: (Boolean) -> Unit,
    onSaveClick: () -> Unit,
    onNotNowClick: () -> Unit,
    onNeverAskClick: () -> Unit,
    isApp: Boolean,
) {
    var passwordRevealed by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onNotNowClick,
        title = { Text(stringResource(R.string.autofill_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.isAlreadySaved) {
                    Text(
                        text = stringResource(R.string.autofill_save_already_saved),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    OutlinedTextField(
                        value = state.title,
                        onValueChange = onTitleChange,
                        label = { Text(stringResource(R.string.autofill_save_field_title)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = state.username,
                        onValueChange = onUsernameChange,
                        label = { Text(stringResource(R.string.autofill_save_field_username)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = state.password,
                        onValueChange = onPasswordChange,
                        label = { Text(stringResource(R.string.autofill_save_field_password)) },
                        singleLine = true,
                        visualTransformation = if (passwordRevealed) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { passwordRevealed = !passwordRevealed }) {
                                Icon(
                                    imageVector = if (passwordRevealed) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = null,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (state.existingTitle != null) {
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = !state.isUpdateSelected,
                                        onClick = { onToggleUpdateChoice(false) },
                                    ),
                            ) {
                                RadioButton(
                                    selected = !state.isUpdateSelected,
                                    onClick = { onToggleUpdateChoice(false) },
                                )
                                Text(
                                    text = stringResource(R.string.autofill_save_choice_new),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = state.isUpdateSelected,
                                        onClick = { onToggleUpdateChoice(true) },
                                    ),
                            ) {
                                RadioButton(
                                    selected = state.isUpdateSelected,
                                    onClick = { onToggleUpdateChoice(true) },
                                )
                                Text(
                                    text = stringResource(R.string.autofill_save_choice_update, state.existingTitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!state.isAlreadySaved) {
                Button(onClick = onSaveClick) {
                    Text(stringResource(R.string.autofill_save_action_save))
                }
            } else {
                Button(onClick = onNotNowClick) {
                    Text(stringResource(R.string.import_result_done))
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onNeverAskClick) {
                    val label = if (isApp) {
                        stringResource(R.string.autofill_save_action_never_app)
                    } else {
                        stringResource(R.string.autofill_save_action_never)
                    }
                    Text(label)
                }
                TextButton(onClick = onNotNowClick) {
                    Text(stringResource(R.string.autofill_save_action_not_now))
                }
            }
        },
    )
}

