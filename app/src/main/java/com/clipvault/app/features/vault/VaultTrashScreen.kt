package com.clipvault.app.features.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.RetentionPreferences
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.components.WindowSecurityEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VaultTrashUiState(
    val trashedSummaries: List<VaultEntrySummary> = emptyList(),
    val trashRetention: TrashRetention = TrashRetention.DEFAULT,
    val isLoading: Boolean = false,
    val userMessage: String? = null,
    val itemToDeletePermanently: VaultEntrySummary? = null,
    val showEmptyTrashConfirmation: Boolean = false,
)

@HiltViewModel
class VaultTrashViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    retentionPreferences: RetentionPreferences,
) : ViewModel() {

    private val _userMessage = MutableStateFlow<String?>(null)
    private val _itemToDeletePermanently = MutableStateFlow<VaultEntrySummary?>(null)
    private val _showEmptyTrashConfirmation = MutableStateFlow(false)

    private val trashFlow = vaultRepository.observeTrash().map { result ->
        when (result) {
            is VaultResult.Success -> result.data
            else -> emptyList()
        }
    }

    private val retentionFlow = retentionPreferences.retentionSettingsFlow.map { it.trashRetention }

    val uiState: StateFlow<VaultTrashUiState> = combine(
        trashFlow,
        retentionFlow,
        _userMessage,
        _itemToDeletePermanently,
        _showEmptyTrashConfirmation,
    ) { summaries, retention, msg, toDelete, showEmpty ->
        VaultTrashUiState(
            trashedSummaries = summaries,
            trashRetention = retention,
            isLoading = false,
            userMessage = msg,
            itemToDeletePermanently = toDelete,
            showEmptyTrashConfirmation = showEmpty,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VaultTrashUiState(isLoading = true),
    )

    init {
        viewModelScope.launch {
            lockManager.state.collect { state ->
                if (state is LockState.Locked || state is LockState.SetupRequired) {
                    _userMessage.value = null
                    _itemToDeletePermanently.value = null
                    _showEmptyTrashConfirmation.value = false
                }
            }
        }
    }

    fun restore(id: Long) {
        viewModelScope.launch {
            val result = vaultRepository.restore(listOf(id))
            if (result is VaultResult.Success) {
                _userMessage.value = "Entry restored"
            }
        }
    }

    fun promptDeletePermanently(summary: VaultEntrySummary) {
        _itemToDeletePermanently.value = summary
    }

    fun dismissDeletePermanently() {
        _itemToDeletePermanently.value = null
    }

    fun confirmDeletePermanently(id: Long) {
        viewModelScope.launch {
            val result = vaultRepository.deletePermanently(listOf(id))
            _itemToDeletePermanently.value = null
            if (result is VaultResult.Success) {
                _userMessage.value = "Permanently deleted"
            }
        }
    }

    fun promptEmptyTrash() {
        if (uiState.value.trashedSummaries.isNotEmpty()) {
            _showEmptyTrashConfirmation.value = true
        }
    }

    fun dismissEmptyTrash() {
        _showEmptyTrashConfirmation.value = false
    }

    fun confirmEmptyTrash() {
        viewModelScope.launch {
            val result = vaultRepository.emptyTrash()
            _showEmptyTrashConfirmation.value = false
            if (result is VaultResult.Success) {
                _userMessage.value = "Trash emptied"
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}

@Composable
fun DeletePermanentlyDialog(
    itemTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_delete_permanently_dialog_title)) },
        text = { Text(stringResource(R.string.vault_delete_permanently_dialog_message, itemTitle)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.vault_action_delete_permanently),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun EmptyTrashDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_empty_trash_dialog_title)) },
        text = { Text(stringResource(R.string.vault_empty_trash_dialog_message, count)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.vault_action_empty_trash),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun VaultTrashItem(
    summary: VaultEntrySummary,
    retention: TrashRetention,
    nowMillis: Long,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val daysRemaining = VaultUiFormatters.calculateDaysRemaining(
        trashedAtMillis = summary.updatedAt,
        retention = retention,
        nowMillis = nowMillis,
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultTypeIcon(type = summary.type, isCorrupted = summary.isCorrupted)

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (!summary.subtitle.isNullOrBlank()) {
                    Text(
                        text = summary.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (daysRemaining != null) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.trash_deletes_in_days,
                            daysRemaining,
                            daysRemaining,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                    )
                }
            }

            IconButton(
                onClick = onRestore,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Restore,
                    contentDescription = stringResource(R.string.vault_action_restore),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            IconButton(
                onClick = onDeletePermanently,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = stringResource(R.string.vault_action_delete_permanently),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultTrashScreen(
    uiState: VaultTrashUiState,
    onBackClick: () -> Unit,
    onRestore: (id: Long) -> Unit,
    onPromptDeletePermanently: (VaultEntrySummary) -> Unit,
    onDismissDeletePermanently: () -> Unit,
    onConfirmDeletePermanently: (id: Long) -> Unit,
    onPromptEmptyTrash: () -> Unit,
    onDismissEmptyTrash: () -> Unit,
    onConfirmEmptyTrash: () -> Unit,
    onClearUserMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val nowMillis = remember { System.currentTimeMillis() }

    LaunchedEffect(uiState.userMessage) {
        val msg = uiState.userMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearUserMessage()
        }
    }

    if (uiState.itemToDeletePermanently != null) {
        DeletePermanentlyDialog(
            itemTitle = uiState.itemToDeletePermanently.title,
            onConfirm = { onConfirmDeletePermanently(uiState.itemToDeletePermanently.id) },
            onDismiss = onDismissDeletePermanently,
        )
    }

    if (uiState.showEmptyTrashConfirmation) {
        EmptyTrashDialog(
            count = uiState.trashedSummaries.size,
            onConfirm = onConfirmEmptyTrash,
            onDismiss = onDismissEmptyTrash,
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.vault_trash_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    if (uiState.trashedSummaries.isNotEmpty()) {
                        IconButton(onClick = onPromptEmptyTrash) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = stringResource(R.string.vault_action_empty_trash),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(36.dp))
            }
        } else if (uiState.trashedSummaries.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(72.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.vault_trash_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.vault_trash_empty_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = uiState.trashedSummaries,
                    key = { it.id },
                ) { summary ->
                    VaultTrashItem(
                        summary = summary,
                        retention = uiState.trashRetention,
                        nowMillis = nowMillis,
                        onRestore = { onRestore(summary.id) },
                        onDeletePermanently = { onPromptDeletePermanently(summary) },
                        onClick = {
                            onClearUserMessage()
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun VaultTrashRoute(
    onBackClick: () -> Unit,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VaultTrashViewModel = hiltViewModel(),
    vaultViewModel: VaultViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lockState by vaultViewModel.lockState.collectAsStateWithLifecycle()
    val securitySettings by vaultViewModel.securitySettings.collectAsStateWithLifecycle()

    WindowSecurityEffect(
        isSecure = true,
        blockGlobally = securitySettings.blockScreenshotsGlobally,
    )

    DisposableEffect(Unit) {
        vaultViewModel.setVaultScreenVisible(true)
        onDispose {
            vaultViewModel.setVaultScreenVisible(false)
        }
    }

    LaunchedEffect(lockState) {
        if (lockState is LockState.Locked || lockState is LockState.SetupRequired) {
            onLocked()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        vaultViewModel.onUserInteraction()
                    }
                }
            },
    ) {
        VaultTrashScreen(
            uiState = uiState,
            onBackClick = onBackClick,
            onRestore = viewModel::restore,
            onPromptDeletePermanently = viewModel::promptDeletePermanently,
            onDismissDeletePermanently = viewModel::dismissDeletePermanently,
            onConfirmDeletePermanently = viewModel::confirmDeletePermanently,
            onPromptEmptyTrash = viewModel::promptEmptyTrash,
            onDismissEmptyTrash = viewModel::dismissEmptyTrash,
            onConfirmEmptyTrash = viewModel::confirmEmptyTrash,
            onClearUserMessage = viewModel::clearUserMessage,
        )
    }
}

@Preview(name = "Trash Populated")
@Composable
private fun TrashPopulatedPreview() {
    ClipVaultTheme {
        VaultTrashScreen(
            uiState = VaultTrashUiState(
                trashedSummaries = listOf(
                    VaultEntrySummary(
                        id = 1L,
                        type = VaultEntryType.LOGIN,
                        title = "Old Email Account",
                        subtitle = "old@example.com",
                        updatedAt = System.currentTimeMillis() - 86400000L,
                    ),
                ),
            ),
            onBackClick = {},
            onRestore = {},
            onPromptDeletePermanently = {},
            onDismissDeletePermanently = {},
            onConfirmDeletePermanently = {},
            onPromptEmptyTrash = {},
            onDismissEmptyTrash = {},
            onConfirmEmptyTrash = {},
            onClearUserMessage = {},
        )
    }
}

