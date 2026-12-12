package com.clipvault.app.features.health

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.ui.components.WindowSecurityEffect

/**
 * Health audit screen presenting offline security checks, score gauge, and entry fix actions.
 */
@Composable
fun HealthScreen(
    onBackClick: () -> Unit,
    onNavigateToEdit: (entryId: Long) -> Unit,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HealthViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Apply FLAG_SECURE protection
    WindowSecurityEffect(isSecure = true)

    // Rescan on resume if returning from edit
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (uiState.scanState is HealthScanState.Completed) {
                    viewModel.startScan()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.isLocked) {
        if (uiState.isLocked) {
            onLocked()
        }
    }

    // Snackbar for undoing ignore action
    val lastIgnored = uiState.lastIgnoredIssue
    val ignoredMessage = stringResource(R.string.vault_health_issue_ignored)
    val undoLabel = stringResource(R.string.vault_health_undo)

    LaunchedEffect(lastIgnored) {
        if (lastIgnored != null) {
            val result = snackbarHostState.showSnackbar(
                message = ignoredMessage,
                actionLabel = undoLabel,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoIgnore()
            } else {
                viewModel.clearLastIgnored()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        viewModel.onUserInteraction()
                    }
                }
            },
    ) {
        HealthScreenContent(
            uiState = uiState,
            snackbarHostState = snackbarHostState,
            onBackClick = onBackClick,
            onRefresh = viewModel::startScan,
            onFilterSelected = viewModel::setFilter,
            onFixIssue = onNavigateToEdit,
            onIgnoreIssue = viewModel::ignoreIssue,
            onRestoreIssue = viewModel::unignore,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HealthScreenContent(
    uiState: HealthUiState,
    snackbarHostState: SnackbarHostState,
    onBackClick: () -> Unit,
    onRefresh: () -> Unit,
    onFilterSelected: (HealthIssueFilter) -> Unit,
    onFixIssue: (Long) -> Unit,
    onIgnoreIssue: (HealthIssue) -> Unit,
    onRestoreIssue: (HealthIssue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isScanning = uiState.scanState is HealthScanState.Scanning

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_health_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("health_back_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isScanning,
                        modifier = Modifier.testTag("health_rescan_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.vault_health_scan_again),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        when (val state = uiState.scanState) {
            is HealthScanState.Scanning -> {
                HealthScanningProgressView(
                    scanned = state.scanned,
                    total = state.total,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
            is HealthScanState.Completed -> {
                HealthReportView(
                    uiState = uiState,
                    report = state.report,
                    onFilterSelected = onFilterSelected,
                    onFixIssue = onFixIssue,
                    onIgnoreIssue = onIgnoreIssue,
                    onRestoreIssue = onRestoreIssue,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun HealthScanningProgressView(
    scanned: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (total > 0) {
            val progress = scanned.toFloat() / total.toFloat()
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .testTag("health_scan_progress_bar"),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.vault_health_checking_progress, scanned, total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            CircularProgressIndicator()
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.vault_health_score_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HealthReportView(
    uiState: HealthUiState,
    report: HealthReport,
    onFilterSelected: (HealthIssueFilter) -> Unit,
    onFixIssue: (Long) -> Unit,
    onIgnoreIssue: (HealthIssue) -> Unit,
    onRestoreIssue: (HealthIssue) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.testTag("health_report_list"),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HealthScoreGauge(score = report.score)
                Spacer(modifier = Modifier.height(12.dp))
                HealthStatusBadge(score = report.score)
                Spacer(modifier = Modifier.height(6.dp))
                val issuesText = if (uiState.activeIssuesCount > 0) {
                    pluralStringResource(
                        R.plurals.vault_health_issues_count,
                        uiState.activeIssuesCount,
                        uiState.activeIssuesCount,
                    )
                } else if (report.scannedCount > 0) {
                    stringResource(R.string.vault_health_empty_title)
                } else {
                    stringResource(R.string.vault_health_score_empty)
                }
                Text(
                    text = issuesText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (report.unreadableCount > 0) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.vault_health_unreadable_count,
                            report.unreadableCount,
                            report.unreadableCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        item {
            HealthOfflineNotice(
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        item {
            HealthFilterChipsRow(
                selectedFilter = uiState.selectedFilter,
                issueCounts = uiState.issueCountsByFilter,
                onFilterSelected = onFilterSelected,
            )
        }

        if (report.scannedCount == 0) {
            item {
                HealthNoLoginsView()
            }
        } else if (uiState.activeIssuesCount == 0 && uiState.selectedFilter != HealthIssueFilter.IGNORED) {
            item {
                HealthEmptyView()
            }
        } else if (uiState.filteredIssues.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.vault_health_empty_title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(
                items = uiState.filteredIssues,
                key = { it.key },
            ) { issue ->
                HealthIssueCard(
                    issue = issue,
                    isIgnored = issue.key in uiState.ignoredKeys,
                    onFix = { onFixIssue(issue.entryId) },
                    onIgnore = { onIgnoreIssue(issue) },
                    onRestore = { onRestoreIssue(issue) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

