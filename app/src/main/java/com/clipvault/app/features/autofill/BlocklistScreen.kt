package com.clipvault.app.features.autofill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.AutofillPreferences
import com.clipvault.app.data.local.AutofillPreferencesDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BlocklistViewModel @Inject constructor(
    private val preferences: AutofillPreferences,
) : ViewModel() {

    val blocklist: StateFlow<Set<String>> = preferences.settingsFlow
        .map { it.blocklist }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet(),
        )

    fun addItem(item: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val added = preferences.addToBlocklist(item)
            onResult(added)
        }
    }

    fun removeItem(item: String) {
        viewModelScope.launch {
            preferences.removeFromBlocklist(item)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlocklistScreen(
    onBack: () -> Unit,
    viewModel: BlocklistViewModel = hiltViewModel(),
) {
    val blocklist by viewModel.blocklist.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var inputItem by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val invalidMsg = stringResource(R.string.autofill_blocklist_invalid_input)
    val limitMsg = stringResource(R.string.autofill_blocklist_limit_reached)
    val addedMsg = stringResource(R.string.autofill_blocklist_added)
    val removedMsg = stringResource(R.string.autofill_blocklist_removed)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.autofill_blocklist_title)) },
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
        floatingActionButton = {
            if (blocklist.size < AutofillPreferencesDataStore.MAX_BLOCKLIST_ITEMS) {
                FloatingActionButton(onClick = {
                    inputItem = ""
                    inputError = null
                    showAddDialog = true
                }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.autofill_blocklist_add))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.autofill_blocklist_subtitle, blocklist.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp),
            )

            if (blocklist.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = stringResource(R.string.autofill_blocklist_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            } else {
                val sortedList = remember(blocklist) { blocklist.toList().sorted() }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sortedList, key = { it }) { item ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = item,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        viewModel.removeItem(item)
                                        scope.launch { snackbarHostState.showSnackbar(removedMsg) }
                                    },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.autofill_blocklist_remove),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.autofill_blocklist_add_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inputItem,
                        onValueChange = {
                            inputItem = it
                            inputError = null
                        },
                        label = { Text(stringResource(R.string.autofill_blocklist_input_hint)) },
                        singleLine = true,
                        isError = inputError != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (inputError != null) {
                        Text(
                            text = inputError ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = inputItem.trim().lowercase()
                        when {
                            !AutofillPreferencesDataStore.isValidBlocklistItem(trimmed) -> {
                                inputError = invalidMsg
                            }
                            blocklist.size >= AutofillPreferencesDataStore.MAX_BLOCKLIST_ITEMS -> {
                                inputError = limitMsg
                            }
                            else -> {
                                viewModel.addItem(trimmed) { success ->
                                    if (success) {
                                        showAddDialog = false
                                        scope.launch { snackbarHostState.showSnackbar(addedMsg) }
                                    } else {
                                        inputError = limitMsg
                                    }
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_add))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
