package com.clipvault.app.features.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.clipvault.app.ui.components.BannerTone
import com.clipvault.app.ui.components.InfoBanner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.clips.FolderFilterChipRow
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.folders.FolderWithCount
import com.clipvault.app.features.folders.MoveToFolderSheet
import com.clipvault.app.features.health.HealthReport
import com.clipvault.app.features.health.HealthScanner
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.components.WindowSecurityEffect
import com.clipvault.app.ui.theme.ClipVaultTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VaultListUiState(
    val filter: VaultFilter = VaultFilter.ALL,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val summaries: List<VaultEntrySummary> = emptyList(),
    val typeCounts: Map<VaultEntryType, Int> = emptyMap(),
    val totalCount: Int = 0,
    val favoritesCount: Int = 0,
    val isLoading: Boolean = false,
    val userMessage: String? = null,
    val corruptedEntryToConfirm: VaultEntrySummary? = null,
    val healthReport: HealthReport? = null,
    val selectedFolderId: Long? = null,
    val folders: List<FolderWithCount> = emptyList(),
)

private data class VaultFilterState(
    val filter: VaultFilter,
    val query: String,
    val isSearchActive: Boolean,
    val folderId: Long?,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
@Suppress("TooManyFunctions")
class VaultListViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    private val healthScanner: HealthScanner,
    private val folderRepository: FolderRepository? = null,
) : ViewModel() {

    private val _filter = MutableStateFlow(VaultFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    private val _userMessage = MutableStateFlow<String?>(null)
    private val _corruptedEntryToConfirm = MutableStateFlow<VaultEntrySummary?>(null)
    private val _selectedFolderId = MutableStateFlow<Long?>(null)

    private val debouncedQuery = _searchQuery
        .debounce(SEARCH_DEBOUNCE_MILLIS)
        .distinctUntilChanged()

    private val countsFlow = vaultRepository.observeCounts().map { result ->
        when (result) {
            is VaultResult.Success -> result.data
            else -> emptyMap()
        }
    }

    private val favoritesFlow = vaultRepository.observeSummaries(favoritesOnly = true).map { result ->
        when (result) {
            is VaultResult.Success -> result.data.size
            else -> 0
        }
    }

    private val foldersFlow = folderRepository?.observeFoldersWithCounts(FolderScope.VAULT)
        ?: flowOf(emptyList())

    private val summariesFlow = combine(
        _filter,
        debouncedQuery,
        _isSearchActive,
        _selectedFolderId,
    ) { filter, query, isSearchActive, folderId ->
        VaultFilterState(filter, query, isSearchActive, folderId)
    }.flatMapLatest { state ->
        val baseFlow = if (state.isSearchActive && state.query.isNotBlank()) {
            val searchResult = vaultRepository.search(state.query)
            val filtered = when (searchResult) {
                is VaultResult.Success -> {
                    var list = searchResult.data
                    if (state.filter.isFavorites) {
                        list = list.filter { it.isFavorite }
                    } else if (state.filter.type != null) {
                        list = list.filter { it.type == state.filter.type }
                    }
                    list
                }
                else -> emptyList()
            }
            flowOf(filtered)
        } else {
            vaultRepository.observeSummaries(
                type = state.filter.type,
                favoritesOnly = state.filter.isFavorites,
            ).map { result ->
                when (result) {
                    is VaultResult.Success -> result.data
                    else -> emptyList()
                }
            }
        }
        baseFlow.map { list ->
            when {
                state.folderId == null -> list
                state.folderId == -1L -> list.filter { it.folderId == null }
                else -> list.filter { it.folderId == state.folderId }
            }
        }
    }

    private val filterStateFlow = combine(_filter, _searchQuery, _isSearchActive, ::Triple)
    private val dataStateFlow = combine(summariesFlow, countsFlow, favoritesFlow, ::Triple)
    private val dialogStateFlow = combine(_userMessage, _corruptedEntryToConfirm, ::Pair)
    private val folderStateFlow = combine(_selectedFolderId, foldersFlow, ::Pair)

    val uiState: StateFlow<VaultListUiState> = combine(
        filterStateFlow,
        dataStateFlow,
        healthScanner.latestReport,
        dialogStateFlow,
        folderStateFlow,
    ) { filterState, dataState, healthReport, dialogState, folderState ->
        val (filter, query, isSearchActive) = filterState
        val (summaries, counts, favoritesCount) = dataState
        val (message, corrupted) = dialogState
        val (folderId, folders) = folderState
        val totalCount = counts.values.sum()
        VaultListUiState(
            filter = filter,
            searchQuery = query,
            isSearchActive = isSearchActive,
            summaries = summaries,
            typeCounts = counts,
            totalCount = totalCount,
            favoritesCount = favoritesCount,
            userMessage = message,
            corruptedEntryToConfirm = corrupted,
            healthReport = healthReport,
            selectedFolderId = folderId,
            folders = folders,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VaultListUiState(isLoading = true),
    )

    fun onSelectFolderId(id: Long?) {
        _selectedFolderId.value = id
    }

    fun moveEntryToFolder(entryId: Long, folderId: Long?) {
        viewModelScope.launch {
            folderRepository?.moveItems(FolderScope.VAULT, listOf(entryId), folderId)
        }
    }

    init {
        viewModelScope.launch {
            lockManager.state.collect { state ->
                if (state is LockState.Locked || state is LockState.SetupRequired) {
                    _searchQuery.value = ""
                    _isSearchActive.value = false
                    _userMessage.value = null
                    _corruptedEntryToConfirm.value = null
                }
            }
        }
    }

    fun setFilter(filter: VaultFilter) {
        _filter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) {
            _searchQuery.value = ""
        }
    }

    fun toggleFavorite(id: Long, currentIsFavorite: Boolean) {
        viewModelScope.launch {
            vaultRepository.setFavorite(id, !currentIsFavorite)
        }
    }

    fun moveToTrash(id: Long) {
        viewModelScope.launch {
            val result = vaultRepository.moveToTrash(listOf(id))
            if (result is VaultResult.Success) {
                _userMessage.value = "Moved to trash"
            }
        }
    }

    fun confirmDeleteCorrupted(summary: VaultEntrySummary) {
        _corruptedEntryToConfirm.value = summary
    }

    fun dismissCorruptedDialog() {
        _corruptedEntryToConfirm.value = null
    }

    fun deleteCorruptedPermanently(id: Long) {
        viewModelScope.launch {
            vaultRepository.deletePermanently(listOf(id))
            _corruptedEntryToConfirm.value = null
            _userMessage.value = "Corrupted entry deleted"
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    fun lockVault() {
        lockManager.lock()
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MILLIS = 250L
    }
}

@Composable
fun CorruptedEntryDialog(
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_corrupted_dialog_title)) },
        text = { Text(stringResource(R.string.vault_corrupted_dialog_message)) },
        confirmButton = {
            TextButton(onClick = onConfirmDelete) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultListScreen(
    uiState: VaultListUiState,
    onFilterChange: (VaultFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onToggleFavorite: (id: Long, currentIsFavorite: Boolean) -> Unit,
    onMoveToTrash: (id: Long) -> Unit,
    onNavigateToDetail: (id: Long) -> Unit,
    onNavigateToCreate: (type: VaultEntryType) -> Unit,
    onNavigateToTrash: () -> Unit,
    onNavigateToHealth: () -> Unit,
    onLockNow: () -> Unit,
    onConfirmDeleteCorrupted: (summary: VaultEntrySummary) -> Unit,
    onDismissCorruptedDialog: () -> Unit,
    onDeleteCorruptedPermanently: (id: Long) -> Unit,
    onClearUserMessage: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectFolderId: (Long?) -> Unit = {},
    onMoveToFolder: (Long, Long?) -> Unit = { _, _ -> },
    onNavigateToAuthenticator: () -> Unit = {},
    onNavigateToImport: () -> Unit = {},
) {
    WindowSecurityEffect()
    var showTypePicker by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var movingEntryId by remember { mutableStateOf<Long?>(null) }
    var hintDismissed by rememberSaveable { mutableStateOf(false) }
    var backupReminderDismissed by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(uiState.userMessage) {
        val msg = uiState.userMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearUserMessage()
        }
    }

    if (showTypePicker) {
        VaultTypePickerSheet(
            onSelectType = onNavigateToCreate,
            onDismiss = { showTypePicker = false },
        )
    }

    if (uiState.corruptedEntryToConfirm != null) {
        CorruptedEntryDialog(
            onConfirmDelete = {
                onDeleteCorruptedPermanently(uiState.corruptedEntryToConfirm.id)
            },
            onDismiss = onDismissCorruptedDialog,
        )
    }

    if (movingEntryId != null) {
        val entry = uiState.summaries.firstOrNull { it.id == movingEntryId }
        MoveToFolderSheet(
            currentFolderId = entry?.folderId,
            folders = uiState.folders,
            onDismiss = { movingEntryId = null },
            onSelectFolder = { targetFolderId ->
                movingEntryId?.let { onMoveToFolder(it, targetFolderId) }
                movingEntryId = null
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (uiState.isSearchActive) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { onSearchActiveChange(false) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_cancel),
                            )
                        }
                    },
                    title = {
                        TextField(
                            value = uiState.searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text(stringResource(R.string.vault_search_hint)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    actions = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                )
                            }
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.title_vault)) },
                    actions = {
                        IconButton(onClick = { onSearchActiveChange(true) }) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(R.string.search_hint),
                            )
                        }
                        IconButton(onClick = onLockNow) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = stringResource(R.string.vault_home_lock_now_button),
                            )
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_actions),
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_action_authenticator)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Key,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onNavigateToAuthenticator()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_health_title)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Security,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onNavigateToHealth()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_trash_title)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onNavigateToTrash()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_overflow_import)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onNavigateToImport()
                                    },
                                )
                            }
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = !uiState.isSearchActive,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                ExtendedFloatingActionButton(
                    onClick = { showTypePicker = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.vault_action_add_entry)) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.folders.isNotEmpty()) {
                FolderFilterChipRow(
                    folders = uiState.folders,
                    selectedFolderId = uiState.selectedFolderId,
                    onSelectFolderId = onSelectFolderId,
                )
            }

            VaultTypeFilterChips(
                selectedFilter = uiState.filter,
                onFilterSelected = onFilterChange,
                typeCounts = uiState.typeCounts,
                totalCount = uiState.totalCount,
                favoritesCount = uiState.favoritesCount,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (uiState.isLoading && uiState.summaries.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp))
                    }
                } else if (uiState.summaries.isEmpty()) {
                    VaultEmptyState(
                        isSearch = uiState.isSearchActive && uiState.searchQuery.isNotEmpty(),
                        searchQuery = uiState.searchQuery,
                        onAddFirstEntry = { showTypePicker = true },
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!uiState.isSearchActive) {
                            if (!hintDismissed) {
                                item(key = "vault_one_time_hint") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        InfoBanner(
                                            message = stringResource(R.string.vault_one_time_hint),
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { hintDismissed = true }) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.action_dismiss),
                                            )
                                        }
                                    }
                                }
                            }
                            if (uiState.totalCount >= 3 && !backupReminderDismissed) {
                                item(key = "vault_backup_reminder") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        InfoBanner(
                                            message = stringResource(R.string.vault_backup_reminder_message),
                                            tone = BannerTone.WARNING,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { backupReminderDismissed = true }) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.action_dismiss),
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "vault_health_summary") {
                                VaultHealthSummaryCard(
                                    report = uiState.healthReport,
                                    onClick = onNavigateToHealth,
                                )
                            }
                        }
                        items(
                            items = uiState.summaries,
                            key = { it.id },
                        ) { summary ->
                            VaultEntryItem(
                                summary = summary,
                                onClick = {
                                    if (summary.isCorrupted) {
                                        onConfirmDeleteCorrupted(summary)
                                    } else {
                                        onNavigateToDetail(summary.id)
                                    }
                                },
                                onToggleFavorite = {
                                    onToggleFavorite(summary.id, summary.isFavorite)
                                },
                                onMoveToTrash = {
                                    onMoveToTrash(summary.id)
                                },
                                onMoveToFolder = {
                                    movingEntryId = summary.id
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Vault List Populated")
@Composable
private fun VaultListPopulatedPreview() {
    ClipVaultTheme {
        VaultListScreen(
            uiState = VaultListUiState(
                summaries = listOf(
                    VaultEntrySummary(
                        id = 1L,
                        type = VaultEntryType.LOGIN,
                        title = "GitHub",
                        subtitle = "u***@domain.com",
                        isFavorite = true,
                        updatedAt = System.currentTimeMillis(),
                    ),
                    VaultEntrySummary(
                        id = 2L,
                        type = VaultEntryType.CARD,
                        title = "Visa Debit",
                        subtitle = "•••• 4242",
                        isFavorite = false,
                        updatedAt = System.currentTimeMillis(),
                    ),
                ),
                totalCount = 2,
            ),
            onFilterChange = {},
            onSearchQueryChange = {},
            onSearchActiveChange = {},
            onToggleFavorite = { _, _ -> },
            onMoveToTrash = {},
            onNavigateToDetail = {},
            onNavigateToCreate = {},
            onNavigateToTrash = {},
            onNavigateToHealth = {},
            onLockNow = {},
            onConfirmDeleteCorrupted = {},
            onDismissCorruptedDialog = {},
            onDeleteCorruptedPermanently = {},
            onClearUserMessage = {},
            onSelectFolderId = {},
            onMoveToFolder = { _, _ -> },
        )
    }
}

