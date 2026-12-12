package com.clipvault.app.features.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.features.clips.SecureClipboardClearer
import com.clipvault.app.features.totp.AutoTimeChecker
import com.clipvault.app.features.totp.TimeSyncWarningBanner
import com.clipvault.app.features.totp.TotpCodeCard
import com.clipvault.app.features.totp.TotpCodeSnapshot
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.totp.TotpSecretHandle
import com.clipvault.app.features.totp.capTotpClearDelay
import com.clipvault.app.features.totp.clearDelaySnackbarRes
import com.clipvault.app.features.totp.rememberTotpClockMillis
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.theme.ClipVaultTheme
import com.clipvault.app.ui.components.WindowSecurityEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class VaultDetailUiState(
    val entry: VaultEntry? = null,
    val revealedFields: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val isNotFound: Boolean = false,
    val isCorrupted: Boolean = false,
    val userMessage: String? = null,
    @param:StringRes val userMessageRes: Int? = null,
    val securitySettings: SecuritySettings = SecuritySettings(),
    val isAutoTimeEnabled: Boolean = true,
    val hasValidTotp: Boolean = false,
    val totpConfig: TotpConfig = TotpConfig(),
    val totpIssuer: String? = null,
)

@Suppress("LongParameterList", "TooManyFunctions")
@HiltViewModel
class VaultDetailViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    private val clipboardHelper: ClipboardHelper,
    private val secureClipboardClearer: SecureClipboardClearer,
    private val securityPreferences: SecurityPreferences,
    savedStateHandle: SavedStateHandle,
    val timeProvider: TimeProvider = SystemTimeProvider(),
    private val totpEngine: TotpEngine = TotpEngine(timeProvider),
    private val autoTimeChecker: AutoTimeChecker = AutoTimeChecker { true },
) : ViewModel() {

    private val entryId: Long = savedStateHandle.get<Long>("id") ?: 0L

    private val _uiState = MutableStateFlow(VaultDetailUiState(isLoading = true))
    val uiState: StateFlow<VaultDetailUiState> = _uiState.asStateFlow()

    private val revealTimers = ConcurrentHashMap<String, Job>()
    private var lastMarkUsedTime: Long = 0L
    private var totpHandle: TotpSecretHandle? = null

    init {
        if (entryId > 0L) {
            loadEntry(entryId)
        }

        viewModelScope.launch {
            securityPreferences.securitySettingsFlow.collect { settings ->
                _uiState.update { it.copy(securitySettings = settings) }
            }
        }

        viewModelScope.launch {
            lockManager.state.collect { state ->
                if (state is LockState.Locked || state is LockState.SetupRequired) {
                    clearSensitiveMemory()
                }
            }
        }
    }

    fun loadEntry(id: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            when (val result = vaultRepository.getEntry(id, markUsed = false)) {
                is VaultResult.Success -> {
                    val login = result.data.payload as? LoginPayload
                    val config = login?.totpConfig ?: TotpConfig()
                    totpHandle?.close()
                    totpHandle = login?.totpSecret
                        ?.takeIf { it.isNotBlank() }
                        ?.let { secret -> totpEngine.openHandle(secret, config).getOrNull() }
                    _uiState.update {
                        it.copy(
                            entry = result.data,
                            isLoading = false,
                            isNotFound = false,
                            isCorrupted = false,
                            isAutoTimeEnabled = autoTimeChecker.isAutoTimeEnabled(),
                            hasValidTotp = totpHandle != null,
                            totpConfig = config,
                            totpIssuer = login?.totpIssuer,
                        )
                    }
                }
                is VaultResult.NotFound -> {
                    _uiState.update {
                        it.copy(
                            entry = null,
                            isLoading = false,
                            isNotFound = true,
                        )
                    }
                }
                is VaultResult.Locked -> {
                    clearSensitiveMemory()
                }
                is VaultResult.Failure -> {
                    val isCorrupted = result.error is VaultError.Corrupted
                    _uiState.update {
                        it.copy(
                            entry = null,
                            isLoading = false,
                            isCorrupted = isCorrupted,
                            userMessage = if (!isCorrupted) result.error.toUserMessage() else null,
                        )
                    }
                }
            }
        }
    }

    fun toggleFieldReveal(fieldKey: String) {
        val currentRevealed = _uiState.value.revealedFields
        if (currentRevealed.contains(fieldKey)) {
            revealTimers.remove(fieldKey)?.cancel()
            _uiState.update { it.copy(revealedFields = it.revealedFields - fieldKey) }
        } else {
            _uiState.update { it.copy(revealedFields = it.revealedFields + fieldKey) }
            val timerJob = viewModelScope.launch {
                delay(REVEAL_TIMEOUT_MILLIS)
                _uiState.update { it.copy(revealedFields = it.revealedFields - fieldKey) }
                revealTimers.remove(fieldKey)
            }
            revealTimers.put(fieldKey, timerJob)?.cancel()
        }
    }

    fun copyField(text: String, isSensitive: Boolean) {
        clipboardHelper.copy(text, isSensitive = isSensitive)
        viewModelScope.launch {
            if (isSensitive) {
                val settings = securityPreferences.securitySettingsFlow.first()
                val hash = ContentHasher.sha256Hex(ContentHasher.normalize(text))
                secureClipboardClearer.scheduleClear(hash, settings.clearDelay)
                val msg = when (settings.clearDelay) {
                    ClearDelay.OFF -> "Copied"
                    ClearDelay.SEC_15 -> "Copied. Clipboard clears in 15 s"
                    ClearDelay.SEC_30 -> "Copied. Clipboard clears in 30 s"
                    ClearDelay.SEC_60 -> "Copied. Clipboard clears in 60 s"
                    ClearDelay.MIN_2 -> "Copied. Clipboard clears in 2 min"
                }
                _uiState.update { it.copy(userMessage = msg) }
            } else {
                _uiState.update { it.copy(userMessage = "Copied") }
            }
        }

        val currentEntry = _uiState.value.entry ?: return
        recordMarkUsedDebounced(currentEntry.id)
    }

    fun generateTotpSnapshot(nowMillis: Long = timeProvider.nowMillis()): TotpCodeSnapshot? {
        val handle = totpHandle ?: return null
        return totpEngine.generateSnapshot(handle, nowMillis).getOrNull()
    }

    fun copyTotpCode(code: String) {
        clipboardHelper.copy(code, isSensitive = true)
        viewModelScope.launch {
            val rawDelay = securityPreferences.securitySettingsFlow.first().clearDelay
            val effectiveDelay = capTotpClearDelay(rawDelay)
            val hash = ContentHasher.sha256Hex(ContentHasher.normalize(code))
            secureClipboardClearer.scheduleClear(hash, effectiveDelay)
            _uiState.update { it.copy(userMessageRes = clearDelaySnackbarRes(effectiveDelay)) }
        }
        val currentEntry = _uiState.value.entry ?: return
        recordMarkUsedDebounced(currentEntry.id)
    }

    private fun recordMarkUsedDebounced(id: Long) {
        val now = timeProvider.nowMillis()
        if (now - lastMarkUsedTime > MARK_USED_DEBOUNCE_MILLIS) {
            lastMarkUsedTime = now
            viewModelScope.launch {
                vaultRepository.getEntry(id, markUsed = true)
            }
        }
    }

    fun toggleFavorite() {
        val currentEntry = _uiState.value.entry ?: return
        val newFav = !currentEntry.isFavorite
        viewModelScope.launch {
            val result = vaultRepository.setFavorite(currentEntry.id, newFav)
            if (result is VaultResult.Success) {
                _uiState.update {
                    it.copy(entry = currentEntry.copy(isFavorite = newFav))
                }
            }
        }
    }

    fun moveToTrash(onSuccess: () -> Unit) {
        val currentEntry = _uiState.value.entry ?: return
        viewModelScope.launch {
            val result = vaultRepository.moveToTrash(listOf(currentEntry.id))
            if (result is VaultResult.Success) {
                onSuccess()
            } else {
                _uiState.update { it.copy(userMessage = "Failed to move to trash") }
            }
        }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null, userMessageRes = null) }
    }

    private fun clearSensitiveMemory() {
        totpHandle?.close()
        totpHandle = null
        revealTimers.values.forEach { it.cancel() }
        revealTimers.clear()
        _uiState.value = VaultDetailUiState(isLoading = false)
    }

    override fun onCleared() {
        super.onCleared()
        clearSensitiveMemory()
    }

    companion object {
        const val REVEAL_TIMEOUT_MILLIS: Long = 30_000L
        private const val MARK_USED_DEBOUNCE_MILLIS: Long = 5_000L
    }
}

private fun VaultError.toUserMessage(): String = when (this) {
    is VaultError.Corrupted -> "Entry is corrupted"
    is VaultError.UnsupportedPayloadVersion -> "Unsupported entry version"
    is VaultError.ValidationFailed -> reason
    is VaultError.StorageError -> cause?.message ?: "Database error"
    is VaultError.CryptoFailure -> message
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun VaultDetailScreen(
    uiState: VaultDetailUiState,
    onBackClick: () -> Unit,
    onEditClick: (id: Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveToTrash: () -> Unit,
    onToggleReveal: (fieldKey: String) -> Unit,
    onCopyField: (text: String, isSensitive: Boolean) -> Unit,
    onClearUserMessage: () -> Unit,
    modifier: Modifier = Modifier,
    totpSnapshotProvider: (Long) -> TotpCodeSnapshot? = { null },
    timeProvider: TimeProvider = SystemTimeProvider(),
    onCopyTotpCode: (String) -> Unit = { code -> onCopyField(code, true) },
) {
    val context = LocalContext.current
    var showOverflowMenu by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.userMessage, uiState.userMessageRes) {
        val msg = uiState.userMessage ?: uiState.userMessageRes?.let { context.getString(it) }
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearUserMessage()
        }
    }

    val entry = uiState.entry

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
                title = { Text(entry?.title ?: "") },
                actions = {
                    if (entry != null) {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (entry.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = stringResource(
                                    if (entry.isFavorite) {
                                        R.string.vault_action_unfavorite
                                    } else {
                                        R.string.vault_action_favorite
                                    },
                                ),
                                tint = if (entry.isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        IconButton(onClick = { onEditClick(entry.id) }) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.vault_action_edit),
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
                                    text = { Text(stringResource(R.string.vault_action_move_to_trash)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onMoveToTrash()
                                    },
                                )
                            }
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
        } else if (uiState.isNotFound) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.vault_load_failed),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else if (entry != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VaultTypeIcon(type = entry.type, isCorrupted = false)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(
                                when (entry.type) {
                                    VaultEntryType.LOGIN -> R.string.vault_type_login
                                    VaultEntryType.SECURE_NOTE -> R.string.vault_type_secure_note
                                    VaultEntryType.CARD -> R.string.vault_type_card
                                    VaultEntryType.WIFI -> R.string.vault_type_wifi
                                    VaultEntryType.IDENTITY -> R.string.vault_type_identity
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                when (val payload = entry.payload) {
                    is LoginPayload -> LoginDetailContent(
                        payload = payload,
                        revealedFields = uiState.revealedFields,
                        onToggleReveal = onToggleReveal,
                        onCopy = onCopyField,
                        totpContent = if (uiState.hasValidTotp) {
                            {
                                VaultDetailTotpSection(
                                    uiState = uiState,
                                    totpSnapshotProvider = totpSnapshotProvider,
                                    timeProvider = timeProvider,
                                    onToggleReveal = { onToggleReveal("totp_code") },
                                    onCopyTotpCode = onCopyTotpCode,
                                )
                            }
                        } else {
                            null
                        },
                    )
                    is SecureNotePayload -> SecureNoteDetailContent(
                        payload = payload,
                        onCopy = onCopyField,
                    )
                    is CardPayload -> CardDetailContent(
                        payload = payload,
                        revealedFields = uiState.revealedFields,
                        onToggleReveal = onToggleReveal,
                        onCopy = onCopyField,
                    )
                    is WifiPayload -> WifiDetailContent(
                        payload = payload,
                        revealedFields = uiState.revealedFields,
                        onToggleReveal = onToggleReveal,
                        onCopy = onCopyField,
                    )
                    is IdentityPayload -> IdentityDetailContent(
                        payload = payload,
                        revealedFields = uiState.revealedFields,
                        onToggleReveal = onToggleReveal,
                        onCopy = onCopyField,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.vault_meta_updated,
                            VaultUiFormatters.formatTimestamp(entry.updatedAt),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (entry.lastUsedAt != null) {
                        Text(
                            text = stringResource(
                                R.string.vault_meta_last_used,
                                VaultUiFormatters.formatTimestamp(entry.lastUsedAt),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VaultEntryDetailRoute(
    id: Long,
    onBackClick: () -> Unit,
    onEditClick: (id: Long) -> Unit,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VaultDetailViewModel = hiltViewModel(),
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

    LaunchedEffect(id) {
        viewModel.loadEntry(id)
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
        VaultDetailScreen(
            uiState = uiState,
            onBackClick = onBackClick,
            onEditClick = onEditClick,
            onToggleFavorite = viewModel::toggleFavorite,
            onMoveToTrash = {
                viewModel.moveToTrash(onSuccess = onBackClick)
            },
            onToggleReveal = viewModel::toggleFieldReveal,
            onCopyField = viewModel::copyField,
            onClearUserMessage = viewModel::clearUserMessage,
            totpSnapshotProvider = viewModel::generateTotpSnapshot,
            timeProvider = viewModel.timeProvider,
            onCopyTotpCode = viewModel::copyTotpCode,
        )
    }
}

@Composable
private fun VaultDetailTotpSection(
    uiState: VaultDetailUiState,
    totpSnapshotProvider: (Long) -> TotpCodeSnapshot?,
    timeProvider: TimeProvider,
    onToggleReveal: () -> Unit,
    onCopyTotpCode: (String) -> Unit,
) {
    val nowMillis by rememberTotpClockMillis(timeProvider = timeProvider, enabled = true)
    val snapshot = totpSnapshotProvider(nowMillis) ?: return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.totp_section_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (uiState.securitySettings.showTimeWarning && !uiState.isAutoTimeEnabled) {
            TimeSyncWarningBanner()
        }
        TotpCodeCard(
            snapshot = snapshot,
            periodSeconds = uiState.totpConfig.periodSeconds,
            groupDigits = uiState.securitySettings.groupCodeDigits,
            hideUntilTapped = uiState.securitySettings.hideCodesUntilTapped,
            isRevealed = uiState.revealedFields.contains("totp_code"),
            onRevealClick = onToggleReveal,
            onCopyCode = onCopyTotpCode,
            issuer = uiState.totpIssuer,
        )
    }
}

