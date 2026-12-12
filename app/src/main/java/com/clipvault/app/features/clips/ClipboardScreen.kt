package com.clipvault.app.features.clips

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import com.clipvault.app.features.onboarding.SetupStatusDetector
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import com.clipvault.app.ui.components.AppSearchField
import com.clipvault.app.ui.components.ClipSkeletonCard
import com.clipvault.app.ui.theme.rememberAnimationsEnabled
import androidx.compose.material.icons.filled.Info
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.features.rules.RuleValidation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.dao.ClipCounts
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.folders.MoveToFolderSheet
import com.clipvault.app.features.tools.DefaultSmartActionLauncher
import com.clipvault.app.features.tools.LaunchResult
import com.clipvault.app.features.tools.LookalikeLinkDialog
import com.clipvault.app.features.tools.MergeSheet
import com.clipvault.app.features.tools.MoreActionsSheet
import com.clipvault.app.features.tools.RejectionReason
import com.clipvault.app.features.tools.SmartAction
import com.clipvault.app.features.tools.SmartActions
import com.clipvault.app.features.tools.ToolSheet
import com.clipvault.app.features.tools.ToolsEngine
import com.clipvault.app.features.tools.UpiConfirmDialog
import com.clipvault.app.ui.theme.ClipVaultTheme
import kotlinx.coroutines.launch

/**
 * Stateful destination route collecting state from [ClipboardViewModel] and managing UI side-effects.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipboardRoute(
    modifier: Modifier = Modifier,
    viewModel: ClipboardViewModel = hiltViewModel(),
    clipboardHelper: ClipboardHelper? = null,
    onNavigateToScan: () -> Unit = {},
    onNavigateToVault: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val spacing = ClipVaultTheme.spacing
    val animationsEnabled = rememberAnimationsEnabled()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val uiLauncher = remember(context) { DefaultSmartActionLauncher(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        viewModel.refreshSetupStatus()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSetupStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Handle transient user messages and snackbars
    val userMessage = uiState.userMessage
    LaunchedEffect(userMessage) {
        if (userMessage != null) {
            when (userMessage) {
                is UiMessage.MovedToTrash -> {
                    coroutineScope.launch {
                        val message = context.resources.getQuantityString(
                            R.plurals.msg_moved_to_trash,
                            userMessage.count,
                            userMessage.count,
                        )
                        val result = snackbarHostState.showSnackbar(
                            message = message,
                            actionLabel = context.getString(R.string.action_undo),
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onUndoTrash()
                        }
                    }
                }
                is UiMessage.Restored -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            context.resources.getQuantityString(
                                R.plurals.msg_restored,
                                userMessage.count,
                                userMessage.count,
                            ),
                        )
                    }
                }
                is UiMessage.DeletedPermanently -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            context.resources.getQuantityString(
                                R.plurals.msg_deleted_permanently,
                                userMessage.count,
                                userMessage.count,
                            ),
                        )
                    }
                }
                is UiMessage.TrashEmptied -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.msg_trash_emptied))
                    }
                }
                is UiMessage.Copied -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.msg_copied))
                    }
                }
                is UiMessage.CopiedWithClear -> {
                    coroutineScope.launch {
                        val stringRes = when (userMessage.delay) {
                            ClearDelay.OFF -> R.string.msg_copied
                            ClearDelay.SEC_15 -> R.string.snackbar_copied_clears_15s
                            ClearDelay.SEC_30 -> R.string.snackbar_copied_clears_30s
                            ClearDelay.SEC_60 -> R.string.snackbar_copied_clears_60s
                            ClearDelay.MIN_2 -> R.string.snackbar_copied_clears_2m
                        }
                        snackbarHostState.showSnackbar(context.getString(stringRes))
                    }
                }
                is UiMessage.ExpiryUpdated -> {
                    coroutineScope.launch {
                        val msgRes = if (userMessage.hasExpiry) {
                            R.string.msg_expiry_updated
                        } else {
                            R.string.msg_expiry_removed
                        }
                        snackbarHostState.showSnackbar(context.getString(msgRes))
                    }
                }
                is UiMessage.SmartActionError -> {
                    coroutineScope.launch {
                        val msgRes = when (val res = userMessage.result) {
                            LaunchResult.NoApp -> R.string.smart_action_error_no_app
                            is LaunchResult.Rejected -> if (res.reason == RejectionReason.UNSUPPORTED_SCHEME) {
                                R.string.smart_action_error_unsupported
                            } else {
                                R.string.smart_action_error_failed
                            }
                            else -> R.string.smart_action_error_failed
                        }
                        snackbarHostState.showSnackbar(context.getString(msgRes))
                    }
                }
                is UiMessage.SavedAsNewClip -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.tools_saved_new_clip))
                    }
                }
                is UiMessage.MergedSaved -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.msg_merged_saved))
                    }
                }
                is UiMessage.NothingToMergeOrCopy -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.merge_nothing_to_merge))
                    }
                }
                is UiMessage.CopiedCount -> {
                    coroutineScope.launch {
                        val msg = if (userMessage.skippedSensitiveCount > 0) {
                            context.resources.getQuantityString(
                                R.plurals.msg_copied_count_skipped_sensitive,
                                userMessage.skippedSensitiveCount,
                                userMessage.copiedCount,
                                userMessage.skippedSensitiveCount,
                            )
                        } else {
                            context.resources.getQuantityString(
                                R.plurals.msg_copied_count,
                                userMessage.copiedCount,
                                userMessage.copiedCount,
                            )
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                }
                is UiMessage.Error -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(userMessage.message)
                    }
                }
            }
            viewModel.onUserMessageShown()
        }
    }

    ClipboardScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onFilterChange = viewModel::onFilterChange,
        onClipClick = { clip ->
            if (uiState.isSelectionMode) {
                viewModel.onToggleSelection(clip.id)
            } else {
                clipboardHelper?.let { helper ->
                    val shouldNotify = helper.copy(clip.content, clip.isSensitive)
                    viewModel.onClipClick(clip)
                    if (shouldNotify) {
                        viewModel.onClipCopied(clip)
                    }
                } ?: viewModel.onClipClick(clip)
            }
        },
        onClipLongClick = { clip ->
            viewModel.onToggleSelection(clip.id)
        },
        onTogglePin = viewModel::onTogglePin,
        onToggleFavorite = viewModel::onToggleFavorite,
        onCopyClip = { clip ->
            clipboardHelper?.let { helper ->
                val shouldNotify = helper.copy(clip.content, clip.isSensitive)
                viewModel.onClipClick(clip)
                if (shouldNotify) {
                    viewModel.onClipCopied(clip)
                }
            } ?: run {
                viewModel.copyRawText(clip.content)
                viewModel.onClipClick(clip)
            }
        },
        onShareClip = { clip ->
            shareClip(context, clip.content)
        },
        onTrashClip = viewModel::onTrashClip,
        onRestoreClip = viewModel::onRestoreClip,
        onDeleteClipPermanently = viewModel::onDeleteClipPermanently,
        onSelectAll = viewModel::onSelectAll,
        onClearSelection = viewModel::onClearSelection,
        onTrashSelected = viewModel::onTrashSelected,
        onRestoreSelected = viewModel::onRestoreSelected,
        onDeleteSelectedPermanently = viewModel::onDeleteSelectedPermanently,
        onEmptyTrash = viewModel::onEmptyTrash,
        onAddClip = viewModel::onAddClip,
        onUpdateClipContent = viewModel::onUpdateClipContent,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onSubmitSearch = viewModel::onSubmitSearch,
        onClearSearch = viewModel::onClearSearch,
        onDateFilterChange = viewModel::onDateFilterChange,
        onRemoveRecentSearch = viewModel::onRemoveRecentSearch,
        onClearRecentSearches = viewModel::onClearRecentSearches,
        onSelectFolderId = viewModel::onSelectFolderId,
        onMoveSelectedToFolder = viewModel::moveSelectedToFolder,
        onMoveClipToFolder = viewModel::moveClipToFolder,
        onSetClipExpiry = viewModel::setClipExpiry,
        onSetSelectedExpiry = viewModel::setSelectedExpiry,
        toolsEngine = viewModel.toolsEngine,
        onSmartAction = { clip, action ->
            viewModel.onSmartAction(clip, action, launcherOverride = uiLauncher)
        },
        onConfirmUpiPay = { viewModel.onConfirmPendingUpi(launcherOverride = uiLauncher) },
        onDismissUpiPay = viewModel::onDismissPendingUpi,
        onConfirmLookalikeOpen = { viewModel.onConfirmPendingLookalike(launcherOverride = uiLauncher) },
        onDismissLookalikeOpen = viewModel::onDismissPendingLookalike,
        onCopyRawText = { text ->
            if (clipboardHelper != null) {
                clipboardHelper.copy(text, isSensitive = false)
                viewModel.onShowCopiedMessage()
            } else {
                viewModel.copyRawText(text)
            }
        },
        onSaveToolOutputAsNewClip = viewModel::onSaveToolOutputAsNewClip,
        onCopyMergedClip = { text ->
            if (clipboardHelper != null) {
                clipboardHelper.copy(text, isSensitive = false)
                viewModel.onClearSelection()
                viewModel.onShowCopiedMessage()
            } else {
                viewModel.onCopyMergedClip(text)
            }
        },
        onSaveMergedClip = viewModel::onSaveMergedClip,
        onCopyAllSelected = {
            val selectedClips = viewModel.orderedSelectedClips()
            if (clipboardHelper != null) {
                val merged = com.clipvault.app.features.tools.MergeUtils.mergeClips(
                    clips = selectedClips,
                    config = com.clipvault.app.features.tools.MergeConfig(
                        order = com.clipvault.app.features.tools.MergeOrder.SELECTION_ORDER,
                        separator = com.clipvault.app.features.tools.MergeSeparator.NEWLINE,
                        trimEach = false,
                        removeDuplicates = false,
                    ),
                )
                if (merged.mergedCount > 0) {
                    clipboardHelper.copy(merged.text, isSensitive = false)
                    viewModel.onClearSelection()
                    viewModel.onShowCopiedMessage()
                } else {
                    viewModel.onCopyAllSelected()
                }
            } else {
                viewModel.onCopyAllSelected()
            }
        },
        onShareSelected = {
            val text = viewModel.prepareShareAllSelectedText()
            if (text != null) {
                shareClip(context, text)
            }
        },
        orderedSelectedClips = viewModel.orderedSelectedClips(),
        onNavigateToScan = onNavigateToScan,
        onDismissOemTip = viewModel::dismissOemTip,
        onOpenBatterySettingsClick = {
            val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            try {
                context.startActivity(appDetails)
            } catch (_: Exception) {
                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        },
        onFixSetupClick = {
            val status = uiState.setupStatus
            when {
                !status.isKeyboardEnabled -> {
                    val intent = viewModel.createInputMethodSettingsIntent()
                        ?: Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                    }
                }
                !status.isKeyboardSelected -> viewModel.showInputMethodPicker()
                !status.isVaultSetUp -> onNavigateToVault()
            }
        },
        modifier = modifier,
    )
}

/**
 * Stateless clipboard history screen supporting previews, screenshots, and test automation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod", "LongParameterList")
fun ClipboardScreen(
    uiState: ClipboardUiState,
    snackbarHostState: SnackbarHostState,
    onFilterChange: (ClipFilter) -> Unit,
    onClipClick: (Clip) -> Unit,
    onClipLongClick: (Clip) -> Unit,
    onTogglePin: (Clip) -> Unit,
    onToggleFavorite: (Clip) -> Unit,
    onCopyClip: (Clip) -> Unit,
    onShareClip: (Clip) -> Unit,
    onTrashClip: (Long) -> Unit,
    onRestoreClip: (Long) -> Unit,
    onDeleteClipPermanently: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onTrashSelected: () -> Unit,
    onRestoreSelected: () -> Unit,
    onDeleteSelectedPermanently: () -> Unit,
    onEmptyTrash: () -> Unit,
    onAddClip: (String) -> Unit,
    modifier: Modifier = Modifier,
    onUpdateClipContent: (Long, String) -> Unit = { _, _ -> },
    onSearchQueryChange: (String) -> Unit = {},
    onSubmitSearch: (String) -> Unit = {},
    onClearSearch: () -> Unit = {},
    onDateFilterChange: (DateFilter) -> Unit = {},
    onRemoveRecentSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    onSelectFolderId: (Long?) -> Unit = {},
    onMoveSelectedToFolder: (Long?) -> Unit = {},
    onMoveClipToFolder: (Long, Long?) -> Unit = { _, _ -> },
    onSetClipExpiry: (Long, Long?) -> Unit = { _, _ -> },
    onSetSelectedExpiry: (Long?) -> Unit = {},
    toolsEngine: ToolsEngine = remember { ToolsEngine() },
    onSmartAction: (Clip, SmartAction) -> Unit = { _, _ -> },
    onConfirmUpiPay: () -> Unit = {},
    onDismissUpiPay: () -> Unit = {},
    onConfirmLookalikeOpen: () -> Unit = {},
    onDismissLookalikeOpen: () -> Unit = {},
    onCopyRawText: (String) -> Unit = {},
    onSaveToolOutputAsNewClip: (String) -> Unit = {},
    onCopyMergedClip: (String) -> Unit = {},
    onSaveMergedClip: (String) -> Unit = {},
    onCopyAllSelected: () -> Unit = {},
    onShareSelected: () -> Unit = {},
    orderedSelectedClips: List<Clip> = emptyList(),
    nowMillis: Long = remember { System.currentTimeMillis() },
    onNavigateToScan: () -> Unit = {},
    onFixSetupClick: () -> Unit = {},
    onOpenBatterySettingsClick: () -> Unit = {},
    onDismissOemTip: () -> Unit = {},
) {
    val spacing = ClipVaultTheme.spacing
    val animationsEnabled = rememberAnimationsEnabled()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val isTrashView = uiState.filter == ClipFilter.TRASH

    var isSearchActive by rememberSaveable {
        mutableStateOf(uiState.searchQuery.isNotEmpty() || uiState.dateFilter != DateFilter.ANY)
    }

    var showAddClipSheet by remember { mutableStateOf(false) }
    var clipToDeletePermanently by remember { mutableStateOf<Long?>(null) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var showDeleteSelectedConfirm by remember { mutableStateOf(false) }
    var movingClipId by remember { mutableStateOf<Long?>(null) }
    var isBulkMoveOpen by remember { mutableStateOf(false) }
    var expiryClipId by remember { mutableStateOf<Long?>(null) }
    var isBulkExpiryOpen by remember { mutableStateOf(false) }
    var moreActionsClipId by remember { mutableStateOf<Long?>(null) }
    var toolsClipId by remember { mutableStateOf<Long?>(null) }
    var detailClipId by remember { mutableStateOf<Long?>(null) }
    var showMergeSheet by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    BackHandler(enabled = uiState.isSelectionMode) {
        onClearSelection()
    }

    // Reset scroll position on filter transition
    LaunchedEffect(uiState.filter) {
        listState.scrollToItem(0)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            when {
                uiState.isSelectionMode -> {
                    ClipboardSelectionTopAppBar(
                        selectedCount = uiState.selectedIds.size,
                        isTrashView = isTrashView,
                        onClearSelection = onClearSelection,
                        onSelectAll = onSelectAll,
                        onTrashSelected = onTrashSelected,
                        onRestoreSelected = onRestoreSelected,
                        onDeleteSelectedPermanently = { showDeleteSelectedConfirm = true },
                        onMoveToFolder = { isBulkMoveOpen = true },
                        onSetExpirySelected = { isBulkExpiryOpen = true },
                        onMergeSelected = { showMergeSheet = true },
                        onCopyAllSelected = onCopyAllSelected,
                        onShareSelected = onShareSelected,
                    )
                }
                isSearchActive -> {
                    SearchTopAppBar(
                        query = uiState.searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onSearchSubmit = onSubmitSearch,
                        onCloseSearch = {
                            isSearchActive = false
                            onClearSearch()
                            onDateFilterChange(DateFilter.ANY)
                        },
                    )
                }
                else -> {
                    ClipboardTopAppBar(
                        uiState = uiState,
                        onStartSearch = { isSearchActive = true },
                        onEmptyTrash = { showEmptyTrashConfirm = true },
                    )
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = !uiState.isSelectionMode && !isTrashView && !isSearchActive,
                enter = if (animationsEnabled) scaleIn() + fadeIn() else EnterTransition.None,
                exit = if (animationsEnabled) scaleOut() + fadeOut() else ExitTransition.None,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallFloatingActionButton(
                        onClick = onNavigateToScan,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Icon(
                            Icons.Default.DocumentScanner,
                            contentDescription = stringResource(R.string.title_scan),
                        )
                    }
                    ExtendedFloatingActionButton(
                        onClick = { showAddClipSheet = true },
                        icon = { Icon(Icons.Default.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.action_add_clip)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Accessibility live region announcement for search result count
            if (uiState.isSearching) {
                val resultsAnnouncement = pluralStringResource(
                    R.plurals.search_results_count,
                    uiState.clips.size,
                    uiState.clips.size,
                )
                Box(
                    modifier = Modifier
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = resultsAnnouncement
                        }
                        .size(0.dp),
                )
            }

            // Persistent search bar at top of Clips tab
            if (!isTrashView && !uiState.isSelectionMode && !isSearchActive) {
                AppSearchField(
                    query = uiState.searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = stringResource(R.string.search_clips_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            // Horizontally scrollable folder chip row
            if (!isTrashView && uiState.folders.isNotEmpty()) {
                FolderFilterChipRow(
                    folders = uiState.folders,
                    selectedFolderId = uiState.selectedFolderId,
                    onSelectFolderId = onSelectFolderId,
                )
            }

            // Horizontally scrollable filter chip row
            FilterChipRow(
                currentFilter = uiState.filter,
                onFilterChange = onFilterChange,
            )

            // Date filter row while search is active
            if (isSearchActive || uiState.searchQuery.isNotEmpty() || uiState.dateFilter != DateFilter.ANY) {
                DateFilterChipRow(
                    selectedDateFilter = uiState.dateFilter,
                    onDateFilterChange = onDateFilterChange,
                )
            }

            // Recent searches when query is empty
            if (isSearchActive && uiState.searchQuery.isEmpty() && uiState.recentSearches.isNotEmpty()) {
                RecentSearchesView(
                    recentSearches = uiState.recentSearches,
                    onSelectSearch = onSubmitSearch,
                    onRemoveSearch = onRemoveRecentSearch,
                    onClearAll = onClearRecentSearches,
                )
            }

            // Persistent Setup status card while keyboard is not enabled/selected AND tile not confirmed
            if (SetupStatusDetector.shouldShowSetupCard(uiState.setupStatus) && !isTrashView && !isSearchActive) {
                SetupStatusCard(
                    setupStatus = uiState.setupStatus,
                    onFixClick = onFixSetupClick,
                    onDismiss = null,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            // Separate dismissible OEM battery tip card
            if (SetupStatusDetector.shouldShowOemCard(uiState.setupStatus) && !isTrashView && !isSearchActive) {
                OemBatteryTipCard(
                    oemName = uiState.setupStatus.oemName.ifBlank { "Android" },
                    onOpenSettingsClick = onOpenBatterySettingsClick,
                    onDismiss = onDismissOemTip,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            // Content body
            when {
                uiState.isLoading -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.md),
                    ) {
                        repeat(4) {
                            ClipSkeletonCard()
                        }
                    }
                }
                uiState.clips.isEmpty() -> {
                    EmptyStateView(
                        filter = uiState.filter,
                        onAddClipClick = { showAddClipSheet = true },
                        isSearching = uiState.isSearching,
                        searchQuery = uiState.searchQuery,
                        onClearSearchClick = {
                            onClearSearch()
                            onDateFilterChange(DateFilter.ANY)
                        },
                        showSetupShortcut = SetupStatusDetector.shouldShowSetupCard(uiState.setupStatus),
                        onTryItClick = onFixSetupClick,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    val currentNowMillis = if (uiState.nowMillis > 0L) uiState.nowMillis else nowMillis
                    val sections = remember(uiState.clips, uiState.filter, currentNowMillis) {
                        groupClipsByRecency(
                            clips = uiState.clips,
                            filter = uiState.filter,
                            nowMillis = currentNowMillis,
                        )
                    }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (isTrashView) {
                            item(key = "trash_info_banner") {
                                TrashInfoBanner(
                                    hasTrashItems = uiState.clips.isNotEmpty(),
                                    onEmptyTrashClick = { showEmptyTrashConfirm = true },
                                    trashRetention = uiState.trashRetention,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                        }

                        sections.forEach { section ->
                            item(key = "section_${section.type.name}") {
                                Text(
                                    text = stringResource(section.titleRes),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }

                            items(
                                items = section.clips,
                                key = { it.id },
                                contentType = { "clip_card" },
                            ) { clip ->
                                val cardContent: @Composable (Modifier) -> Unit = { itemModifier ->
                                    ClipCard(
                                        clip = clip,
                                        isSelected = uiState.selectedIds.contains(clip.id),
                                        isSelectionMode = uiState.isSelectionMode,
                                        isTrashView = isTrashView,
                                        nowMillis = currentNowMillis,
                                        matchedTerms = uiState.matchedTerms,
                                        trashRetention = uiState.trashRetention,
                                        onClick = { onClipClick(clip) },
                                        onLongClick = { onClipLongClick(clip) },
                                        onTogglePin = { onTogglePin(clip) },
                                        onToggleFavorite = { onToggleFavorite(clip) },
                                        onCopy = { onCopyClip(clip) },
                                        onShare = { onShareClip(clip) },
                                        onTrash = { onTrashClip(clip.id) },
                                        onRestore = { onRestoreClip(clip.id) },
                                        onDeletePermanently = { clipToDeletePermanently = clip.id },
                                        folder = uiState.foldersMap[clip.folderId],
                                        onMoveToFolder = { movingClipId = clip.id },
                                        onSetExpiry = { expiryClipId = clip.id },
                                        onRemoveExpiry = { onSetClipExpiry(clip.id, null) },
                                        showActionButton = uiState.toolsSettings.showActionButton,
                                        onPrimaryAction = { action -> onSmartAction(clip, action) },
                                        onMoreActions = { moreActionsClipId = clip.id },
                                        onOpenTools = { toolsClipId = clip.id },
                                        onOpenDetail = { detailClipId = clip.id },
                                        modifier = itemModifier,
                                    )
                                }

                                if (!uiState.isSelectionMode && !isTrashView) {
                                    val dismissState = rememberSwipeToDismissBoxState(
                                        confirmValueChange = { value ->
                                            when (value) {
                                                SwipeToDismissBoxValue.StartToEnd -> {
                                                    onTogglePin(clip)
                                                    false
                                                }
                                                SwipeToDismissBoxValue.EndToStart -> {
                                                    onTrashClip(clip.id)
                                                    false
                                                }
                                                SwipeToDismissBoxValue.Settled -> false
                                            }
                                        },
                                    )
                                    SwipeToDismissBox(
                                        state = dismissState,
                                        modifier = Modifier.animateItem(),
                                        backgroundContent = {
                                            val direction = dismissState.dismissDirection
                                            val bgColor = when (direction) {
                                                SwipeToDismissBoxValue.StartToEnd ->
                                                    MaterialTheme.colorScheme.primaryContainer
                                                SwipeToDismissBoxValue.EndToStart ->
                                                    MaterialTheme.colorScheme.errorContainer
                                                SwipeToDismissBoxValue.Settled ->
                                                    MaterialTheme.colorScheme.surface
                                            }
                                            val alignment = when (direction) {
                                                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                                else -> Alignment.CenterEnd
                                            }
                                            Box(
                                                contentAlignment = alignment,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        color = bgColor,
                                                        shape = MaterialTheme.shapes.medium,
                                                    )
                                                    .padding(horizontal = 20.dp),
                                            ) {
                                                when (direction) {
                                                    SwipeToDismissBoxValue.StartToEnd -> Icon(
                                                        imageVector = Icons.Default.PushPin,
                                                        contentDescription = stringResource(R.string.action_pin),
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    )
                                                    SwipeToDismissBoxValue.EndToStart -> Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = stringResource(R.string.action_trash),
                                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                                    )
                                                    SwipeToDismissBoxValue.Settled -> Unit
                                                }
                                            }
                                        },
                                        content = { cardContent(Modifier) },
                                    )
                                } else {
                                    cardContent(if (animationsEnabled) Modifier.animateItem() else Modifier)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    detailClipId?.let { clipId ->
        val clip = uiState.clips.firstOrNull { it.id == clipId }
        if (clip != null && !isTrashView) {
            ClipDetailBottomSheet(
                clip = clip,
                sheetState = sheetState,
                onDismiss = { detailClipId = null },
                onCopy = { onCopyClip(clip) },
                onShare = { onShareClip(clip) },
                onTogglePin = { onTogglePin(clip) },
                onSaveEdit = { newText -> onUpdateClipContent(clip.id, newText) },
                onDelete = { onTrashClip(clip.id) },
            )
        } else {
            detailClipId = null
        }
    }

    // Modal Add Clip Bottom Sheet
    if (showAddClipSheet) {
        AddClipBottomSheet(
            sheetState = sheetState,
            onDismiss = { showAddClipSheet = false },
            onSave = onAddClip,
        )
    }

    // Single Clip Delete Permanently Dialog
    clipToDeletePermanently?.let { clipId ->
        ConfirmationDialog(
            title = stringResource(R.string.dialog_delete_permanent_title),
            message = stringResource(R.string.dialog_delete_permanent_message),
            confirmLabel = stringResource(R.string.action_delete_forever),
            onConfirm = {
                onDeleteClipPermanently(clipId)
                clipToDeletePermanently = null
            },
            onDismiss = { clipToDeletePermanently = null },
        )
    }

    // Bulk Delete Selected Permanently Dialog
    if (showDeleteSelectedConfirm) {
        ConfirmationDialog(
            title = stringResource(R.string.dialog_delete_permanent_title),
            message = stringResource(R.string.dialog_delete_permanent_message),
            confirmLabel = stringResource(R.string.action_delete_forever),
            onConfirm = {
                onDeleteSelectedPermanently()
                showDeleteSelectedConfirm = false
            },
            onDismiss = { showDeleteSelectedConfirm = false },
        )
    }

    // Empty Trash Confirmation Dialog
    if (showEmptyTrashConfirm) {
        val trashCount = uiState.counts.trashCount.coerceAtLeast(uiState.clips.size)
        val message = if (trashCount > 0) {
            stringResource(R.string.dialog_empty_trash_count_message, trashCount)
        } else {
            stringResource(R.string.dialog_empty_trash_message)
        }
        ConfirmationDialog(
            title = stringResource(R.string.dialog_empty_trash_title),
            message = message,
            confirmLabel = stringResource(R.string.action_empty_trash),
            onConfirm = {
                onEmptyTrash()
                showEmptyTrashConfirm = false
            },
            onDismiss = { showEmptyTrashConfirm = false },
        )
    }

    if (movingClipId != null) {
        val clip = uiState.clips.firstOrNull { it.id == movingClipId }
        MoveToFolderSheet(
            currentFolderId = clip?.folderId,
            folders = uiState.folders,
            onSelectFolder = { targetFolderId ->
                movingClipId?.let { onMoveClipToFolder(it, targetFolderId) }
                movingClipId = null
            },
            onCreateFolderClick = { movingClipId = null },
            onDismiss = { movingClipId = null },
        )
    }

    if (isBulkMoveOpen) {
        MoveToFolderSheet(
            currentFolderId = null,
            folders = uiState.folders,
            onSelectFolder = { targetFolderId ->
                onMoveSelectedToFolder(targetFolderId)
                isBulkMoveOpen = false
            },
            onCreateFolderClick = { isBulkMoveOpen = false },
            onDismiss = { isBulkMoveOpen = false },
        )
    }

    expiryClipId?.let { clipId ->
        val clip = uiState.clips.firstOrNull { it.id == clipId }
        SetExpiryDialog(
            hasExistingExpiry = clip?.expiresAt != null,
            onSelectDuration = { duration ->
                onSetClipExpiry(clipId, duration)
                expiryClipId = null
            },
            onDismiss = { expiryClipId = null },
        )
    }

    if (isBulkExpiryOpen) {
        val anyHasExpiry = uiState.clips.any { it.id in uiState.selectedIds && it.expiresAt != null }
        SetExpiryDialog(
            hasExistingExpiry = anyHasExpiry,
            onSelectDuration = { duration ->
                onSetSelectedExpiry(duration)
                isBulkExpiryOpen = false
            },
            onDismiss = { isBulkExpiryOpen = false },
        )
    }

    moreActionsClipId?.let { clipId ->
        val clip = uiState.clips.firstOrNull { it.id == clipId }
        if (clip != null && !clip.isSensitive && !isTrashView) {
            val actions = remember(clip) { SmartActions.actionsFor(clip) }
            MoreActionsSheet(
                clip = clip,
                smartActions = actions,
                onSmartActionClick = { action -> onSmartAction(clip, action) },
                onOpenTextTools = { toolsClipId = clip.id },
                onTogglePin = { onTogglePin(clip) },
                onToggleFavorite = { onToggleFavorite(clip) },
                onCopy = { onCopyClip(clip) },
                onShare = { onShareClip(clip) },
                onMoveToFolder = { movingClipId = clip.id },
                onSetExpiry = { expiryClipId = clip.id },
                onTrash = { onTrashClip(clip.id) },
                onDismiss = { moreActionsClipId = null },
            )
        } else {
            moreActionsClipId = null
        }
    }

    toolsClipId?.let { clipId ->
        val clip = uiState.clips.firstOrNull { it.id == clipId }
        if (clip != null && !clip.isSensitive && !isTrashView) {
            ToolSheet(
                initialText = clip.content,
                toolsEngine = toolsEngine,
                onCopyResult = onCopyRawText,
                onShareResult = { text -> shareClip(context, text) },
                onSaveAsNewClip = onSaveToolOutputAsNewClip,
                onDismiss = { toolsClipId = null },
            )
        } else {
            toolsClipId = null
        }
    }

    if (showMergeSheet) {
        val mergeCandidates = orderedSelectedClips.ifEmpty {
            uiState.clips.filter { it.id in uiState.selectedIds }
        }
        MergeSheet(
            selectedClips = mergeCandidates,
            onCopyMerged = onCopyMergedClip,
            onShareMerged = { text ->
                shareClip(context, text)
                onClearSelection()
            },
            onSaveMergedAsClip = onSaveMergedClip,
            onDismiss = { showMergeSheet = false },
        )
    }

    uiState.pendingUpiConfirm?.let { info ->
        UpiConfirmDialog(
            info = info,
            onConfirm = onConfirmUpiPay,
            onDismiss = onDismissUpiPay,
        )
    }

    uiState.pendingLookalikeConfirm?.let { assessment ->
        LookalikeLinkDialog(
            assessment = assessment,
            onConfirmOpen = onConfirmLookalikeOpen,
            onDismiss = onDismissLookalikeOpen,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetExpiryDialog(
    hasExistingExpiry: Boolean,
    onSelectDuration: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    val minuteMs = 60_000L
    val hourMs = 3_600_000L
    val dayMs = 86_400_000L
    val presets = listOf(
        15 * minuteMs to stringResource(R.string.expiry_preset_15m),
        hourMs to stringResource(R.string.expiry_preset_1h),
        dayMs to stringResource(R.string.expiry_preset_1d),
        7 * dayMs to stringResource(R.string.expiry_preset_7d),
    )
    var showCustom by remember { mutableStateOf(false) }
    var customMinutes by remember { mutableStateOf("30") }
    val customValue = customMinutes.toLongOrNull()
    val customMillis = customValue?.times(minuteMs)
    val isCustomValid = customMillis != null &&
        customMillis in RuleValidation.MIN_EXPIRE_MILLIS..RuleValidation.MAX_EXPIRE_MILLIS

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_expire_in)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEach { (millis, label) ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectDuration(millis) },
                            label = { Text(label) },
                        )
                    }
                    FilterChip(
                        selected = showCustom,
                        onClick = { showCustom = !showCustom },
                        label = { Text(stringResource(R.string.expiry_preset_custom)) },
                    )
                }
                if (showCustom) {
                    OutlinedTextField(
                        value = customMinutes,
                        onValueChange = { customMinutes = it.filter { ch -> ch.isDigit() } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = !isCustomValid,
                        label = { Text(stringResource(R.string.rules_custom_minutes_label)) },
                        supportingText = if (!isCustomValid) {
                            { Text(stringResource(R.string.rules_error_expire_range)) }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            if (showCustom) {
                TextButton(
                    onClick = { customMillis?.let { onSelectDuration(it) } },
                    enabled = isCustomValid,
                ) {
                    Text(stringResource(R.string.action_apply))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
        dismissButton = {
            if (hasExistingExpiry) {
                TextButton(onClick = { onSelectDuration(null) }) {
                    Text(stringResource(R.string.action_remove_expiry))
                }
            } else if (showCustom) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

// =================== PREVIEWS ===================

@Preview(name = "Light Mode", showBackground = true)
@Composable
private fun ClipboardScreenLightPreview() {
    ClipVaultTheme(settings = com.clipvault.app.ui.theme.ThemeSettings()) {
        Surface {
            ClipboardScreen(
                uiState = createSampleUiState(),
                snackbarHostState = remember { SnackbarHostState() },
                onFilterChange = {},
                onClipClick = {},
                onClipLongClick = {},
                onTogglePin = {},
                onToggleFavorite = {},
                onCopyClip = {},
                onShareClip = {},
                onTrashClip = {},
                onRestoreClip = {},
                onDeleteClipPermanently = {},
                onSelectAll = {},
                onClearSelection = {},
                onTrashSelected = {},
                onRestoreSelected = {},
                onDeleteSelectedPermanently = {},
                onEmptyTrash = {},
                onAddClip = {},
                nowMillis = 1_000_000L,
            )
        }
    }
}

@Preview(name = "Dark Mode", showBackground = true)
@Composable
private fun ClipboardScreenDarkPreview() {
    ClipVaultTheme(
        settings = com.clipvault.app.ui.theme.ThemeSettings(
            mode = com.clipvault.app.ui.theme.ThemeMode.DARK,
        ),
    ) {
        Surface {
            ClipboardScreen(
                uiState = createSampleUiState(),
                snackbarHostState = remember { SnackbarHostState() },
                onFilterChange = {},
                onClipClick = {},
                onClipLongClick = {},
                onTogglePin = {},
                onToggleFavorite = {},
                onCopyClip = {},
                onShareClip = {},
                onTrashClip = {},
                onRestoreClip = {},
                onDeleteClipPermanently = {},
                onSelectAll = {},
                onClearSelection = {},
                onTrashSelected = {},
                onRestoreSelected = {},
                onDeleteSelectedPermanently = {},
                onEmptyTrash = {},
                onAddClip = {},
                nowMillis = 1_000_000L,
            )
        }
    }
}

@Preview(name = "Selection Mode", showBackground = true)
@Composable
private fun ClipboardScreenSelectionModePreview() {
    ClipVaultTheme {
        Surface {
            ClipboardScreen(
                uiState = createSampleUiState().copy(
                    isSelectionMode = true,
                    selectedIds = setOf(1L),
                ),
                snackbarHostState = remember { SnackbarHostState() },
                onFilterChange = {},
                onClipClick = {},
                onClipLongClick = {},
                onTogglePin = {},
                onToggleFavorite = {},
                onCopyClip = {},
                onShareClip = {},
                onTrashClip = {},
                onRestoreClip = {},
                onDeleteClipPermanently = {},
                onSelectAll = {},
                onClearSelection = {},
                onTrashSelected = {},
                onRestoreSelected = {},
                onDeleteSelectedPermanently = {},
                onEmptyTrash = {},
                onAddClip = {},
                nowMillis = 1_000_000L,
            )
        }
    }
}

private fun createSampleUiState(): ClipboardUiState = ClipboardUiState(
    isLoading = false,
    counts = ClipCounts(activeCount = 3, trashCount = 0),
    clips = listOf(
        Clip(
            id = 1,
            content = "Your OTP is 482910 valid for 10 minutes",
            type = ClipType.OTP,
            source = ClipSource.KEYBOARD,
            isPinned = true,
            isFavorite = false,
            createdAt = 1_000_000L,
            updatedAt = 1_000_000L,
        ),
        Clip(
            id = 2,
            content = "https://github.com/saurabh-vision/clipvault",
            type = ClipType.URL,
            source = ClipSource.SHARE,
            isPinned = false,
            isFavorite = true,
            copyCount = 3,
            createdAt = 900_000L,
            updatedAt = 900_000L,
        ),
        Clip(
            id = 3,
            content = "4111 1111 1111 1111",
            type = ClipType.TEXT,
            source = ClipSource.MANUAL,
            isSensitive = true,
            createdAt = 800_000L,
            updatedAt = 800_000L,
        ),
    ),
)

@Composable
private fun SetupStatusCard(
    setupStatus: SetupStatus,
    onFixClick: () -> Unit,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val (descriptionRes, actionRes) = when {
        !setupStatus.isKeyboardEnabled ->
            R.string.setup_status_keyboard_enable to R.string.setup_status_fix_now
        !setupStatus.isKeyboardSelected ->
            R.string.setup_status_keyboard_select to R.string.setup_status_fix_now
        else ->
            R.string.setup_status_vault_lock to R.string.setup_status_fix_vault
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(ClipVaultTheme.spacing.md)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(ClipVaultTheme.spacing.sm))
                Text(
                    text = stringResource(R.string.setup_status_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                if (onDismiss != null) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_dismiss),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(descriptionRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onFixClick,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(actionRes))
            }
        }
    }
}

@Composable
private fun OemBatteryTipCard(
    oemName: String,
    onOpenSettingsClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.onboarding_oem_title, oemName),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_dismiss),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.onboarding_oem_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onOpenSettingsClick,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.onboarding_oem_action))
            }
        }
    }
}

