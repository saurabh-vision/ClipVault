package com.clipvault.app.features.totp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.features.vault.VaultViewModel
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.components.WindowSecurityEffect

/**
 * Route hosting the offline TOTP Authenticator screen with screenshot blocking and lock enforcement.
 */
@Composable
fun AuthenticatorRoute(
    onBackClick: () -> Unit,
    onNavigateToEntryDetail: (Long) -> Unit,
    onNavigateToVault: () -> Unit,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuthenticatorViewModel = hiltViewModel(),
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

    LaunchedEffect(Unit) {
        viewModel.loadAccounts()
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
        AuthenticatorScreen(
            uiState = uiState,
            timeProvider = viewModel.timeProvider,
            snapshotProvider = viewModel::snapshotFor,
            onBackClick = onBackClick,
            onSearchQueryChange = viewModel::setSearchQuery,
            onSearchActiveChange = viewModel::setSearchActive,
            onToggleReveal = viewModel::toggleRevealCode,
            onCopyCode = viewModel::copyCode,
            onLongPressEntry = onNavigateToEntryDetail,
            onNavigateToVault = onNavigateToVault,
            onClearSnackbar = viewModel::clearSnackbarMessage,
        )
    }
}

/**
 * Pure UI screen listing live TOTP codes across all active Login entries with a shared ticker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList", "LongMethod")
@Composable
fun AuthenticatorScreen(
    uiState: AuthenticatorUiState,
    snapshotProvider: (AuthenticatorItem, Long) -> TotpCodeSnapshot?,
    onBackClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchActiveChange: (Boolean) -> Unit,
    onToggleReveal: (Long) -> Unit,
    onCopyCode: (Long, String) -> Unit,
    onLongPressEntry: (Long) -> Unit,
    onNavigateToVault: () -> Unit,
    onClearSnackbar: () -> Unit,
    modifier: Modifier = Modifier,
    timeProvider: TimeProvider = SystemTimeProvider(),
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessageRes) {
        val msgRes = uiState.snackbarMessageRes
        if (msgRes != null) {
            snackbarHostState.showSnackbar(context.getString(msgRes))
            onClearSnackbar()
        }
    }

    val nowMillis by rememberTotpClockMillis(
        timeProvider = timeProvider,
        enabled = !uiState.isLocked && uiState.items.isNotEmpty(),
    )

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
                            placeholder = { Text(stringResource(R.string.totp_authenticator_search_hint)) },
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
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_navigate_back),
                            )
                        }
                    },
                    title = { Text(stringResource(R.string.totp_authenticator_title)) },
                    actions = {
                        if (uiState.totalCount > 0) {
                            IconButton(onClick = { onSearchActiveChange(true) }) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = stringResource(R.string.totp_authenticator_search_hint),
                                )
                            }
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                }
            }
            uiState.totalCount == 0 -> {
                AuthenticatorEmptyState(
                    corruptedCount = uiState.corruptedCount,
                    onOpenVault = onNavigateToVault,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (uiState.securitySettings.showTimeWarning && !uiState.isAutoTimeEnabled) {
                        item(key = "time_warning") {
                            TimeSyncWarningBanner()
                        }
                    }
                    if (uiState.corruptedCount > 0) {
                        item(key = "corrupted_banner") {
                            CorruptedAccountsNote(count = uiState.corruptedCount)
                        }
                    }
                    item(key = "info_line") {
                        Text(
                            text = stringResource(R.string.totp_authenticator_info),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (uiState.items.isEmpty()) {
                        item(key = "search_empty") {
                            Text(
                                text = stringResource(R.string.vault_search_empty_desc, uiState.searchQuery),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                            )
                        }
                    } else {
                        items(
                            items = uiState.items,
                            key = { it.entryId },
                        ) { account ->
                            val snapshot = snapshotProvider(account, nowMillis)
                            if (snapshot != null) {
                                TotpCodeCard(
                                    snapshot = snapshot,
                                    periodSeconds = account.config.periodSeconds,
                                    groupDigits = uiState.securitySettings.groupCodeDigits,
                                    hideUntilTapped = uiState.securitySettings.hideCodesUntilTapped,
                                    isRevealed = uiState.revealedIds.contains(account.entryId),
                                    onRevealClick = { onToggleReveal(account.entryId) },
                                    onCopyCode = { code -> onCopyCode(account.entryId, code) },
                                    title = account.title,
                                    issuer = account.issuer,
                                    subtitle = account.username,
                                    isFavorite = account.isFavorite,
                                    onLongClick = { onLongPressEntry(account.entryId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CorruptedAccountsNote(count: Int) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = pluralStringResource(R.plurals.totp_corrupted_skipped, count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun AuthenticatorEmptyState(
    corruptedCount: Int,
    onOpenVault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Key,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.totp_authenticator_empty_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.totp_authenticator_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (corruptedCount > 0) {
            Spacer(modifier = Modifier.height(12.dp))
            CorruptedAccountsNote(count = corruptedCount)
        }
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onOpenVault,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Text(text = stringResource(R.string.totp_authenticator_empty_button))
        }
    }
}
