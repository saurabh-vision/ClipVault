package com.clipvault.app.features.totp

import androidx.annotation.StringRes
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.di.DefaultDispatcher
import com.clipvault.app.features.clips.SecureClipboardClearer
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultError
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

/**
 * Decrypted in-memory Authenticator item owning a wipeable [TotpSecretHandle].
 * Never keeps a plaintext Base32 secret String.
 */
data class AuthenticatorItem(
    val entryId: Long,
    val title: String,
    val username: String?,
    val issuer: String?,
    val isFavorite: Boolean,
    val config: TotpConfig,
    internal val handle: TotpSecretHandle,
) {
    override fun toString(): String = "AuthenticatorItem(id=$entryId, <redacted>)"
}

/**
 * UI State for the offline TOTP Authenticator screen.
 */
data class AuthenticatorUiState(
    val isLoading: Boolean = true,
    val items: List<AuthenticatorItem> = emptyList(),
    val totalCount: Int = 0,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val corruptedCount: Int = 0,
    val isLocked: Boolean = false,
    val isAutoTimeEnabled: Boolean = true,
    val securitySettings: SecuritySettings = SecuritySettings(),
    val revealedIds: Set<Long> = emptySet(),
    @param:StringRes val snackbarMessageRes: Int? = null,
)

/**
 * Pure comparator helper: favorites first, then case-insensitive title, then entry id.
 */
fun sortAuthenticatorItems(items: List<AuthenticatorItem>): List<AuthenticatorItem> =
    items.sortedWith(
        compareByDescending<AuthenticatorItem> { it.isFavorite }
            .thenBy { it.title.lowercase(Locale.ROOT) }
            .thenBy { it.entryId },
    )

/**
 * Pure in-memory filter over [title], [issuer], and [username].
 */
fun filterAuthenticatorItems(items: List<AuthenticatorItem>, query: String): List<AuthenticatorItem> {
    val clean = query.trim().lowercase(Locale.ROOT)
    if (clean.isEmpty()) return items
    return items.filter { item ->
        item.title.lowercase(Locale.ROOT).contains(clean) ||
            (item.issuer?.lowercase(Locale.ROOT)?.contains(clean) == true) ||
            (item.username?.lowercase(Locale.ROOT)?.contains(clean) == true)
    }
}

@Suppress("TooManyFunctions", "LongParameterList")
@HiltViewModel
class AuthenticatorViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    private val clipboardHelper: ClipboardHelper,
    private val secureClipboardClearer: SecureClipboardClearer,
    private val securityPreferences: SecurityPreferences,
    private val totpEngine: TotpEngine,
    val timeProvider: TimeProvider,
    private val autoTimeChecker: AutoTimeChecker,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthenticatorUiState())
    val uiState: StateFlow<AuthenticatorUiState> = _uiState.asStateFlow()

    private val loadedItems = mutableListOf<AuthenticatorItem>()
    private val revealTimers = ConcurrentHashMap<Long, Job>()
    private var loadJob: Job? = null
    private var lastMarkUsedTime: Long = 0L

    init {
        viewModelScope.launch {
            securityPreferences.securitySettingsFlow.collect { settings ->
                _uiState.update { it.copy(securitySettings = settings) }
            }
        }

        viewModelScope.launch {
            lockManager.state.collect { state ->
                if (state is LockState.Locked || state is LockState.SetupRequired) {
                    clearSensitiveMemory(markLocked = true)
                }
            }
        }
    }

    fun loadAccounts() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (lockManager.state.value !is LockState.Unlocked) {
                clearSensitiveMemory(markLocked = true)
                return@launch
            }

            _uiState.update {
                it.copy(
                    isLoading = true,
                    isLocked = false,
                    isAutoTimeEnabled = autoTimeChecker.isAutoTimeEnabled(),
                )
            }

            val outcome = loadInBatches()
            if (outcome == null || lockManager.state.value !is LockState.Unlocked) {
                clearSensitiveMemory(markLocked = true)
                return@launch
            }

            replaceLoadedItems(outcome.items)
            val query = _uiState.value.searchQuery
            _uiState.update {
                it.copy(
                    isLoading = false,
                    totalCount = outcome.items.size,
                    items = filterAuthenticatorItems(outcome.items, query),
                    corruptedCount = outcome.corruptedCount,
                    isLocked = false,
                    isAutoTimeEnabled = autoTimeChecker.isAutoTimeEnabled(),
                )
            }
        }
    }

    fun setSearchQuery(query: String) {
        val currentLoaded = synchronized(loadedItems) { loadedItems.toList() }
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                items = filterAuthenticatorItems(currentLoaded, query),
            )
        }
    }

    fun setSearchActive(active: Boolean) {
        if (!active) {
            setSearchQuery("")
        }
        _uiState.update { it.copy(isSearchActive = active) }
    }

    fun snapshotFor(item: AuthenticatorItem, nowMillis: Long): TotpCodeSnapshot? =
        totpEngine.generateSnapshot(item.handle, nowMillis).getOrNull()

    fun toggleRevealCode(entryId: Long) {
        val currentRevealed = _uiState.value.revealedIds
        if (currentRevealed.contains(entryId)) {
            revealTimers.remove(entryId)?.cancel()
            _uiState.update { it.copy(revealedIds = it.revealedIds - entryId) }
        } else {
            _uiState.update { it.copy(revealedIds = it.revealedIds + entryId) }
            val timerJob = viewModelScope.launch {
                delay(REVEAL_TIMEOUT_MILLIS)
                _uiState.update { it.copy(revealedIds = it.revealedIds - entryId) }
                revealTimers.remove(entryId)
            }
            revealTimers.put(entryId, timerJob)?.cancel()
        }
    }

    fun copyCode(entryId: Long, code: String) {
        clipboardHelper.copy(code, isSensitive = true)
        viewModelScope.launch {
            val rawDelay = securityPreferences.securitySettingsFlow.first().clearDelay
            val effectiveDelay = capTotpClearDelay(rawDelay)
            val hash = ContentHasher.sha256Hex(ContentHasher.normalize(code))
            secureClipboardClearer.scheduleClear(hash, effectiveDelay)
            _uiState.update { it.copy(snackbarMessageRes = clearDelaySnackbarRes(effectiveDelay)) }
        }

        val now = timeProvider.nowMillis()
        if (now - lastMarkUsedTime > MARK_USED_DEBOUNCE_MILLIS) {
            lastMarkUsedTime = now
            viewModelScope.launch {
                vaultRepository.getEntry(entryId, markUsed = true)
            }
        }
    }

    fun clearSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessageRes = null) }
    }

    private suspend fun loadInBatches(): BatchLoadOutcome? = withContext(defaultDispatcher) {
        if (lockManager.state.value !is LockState.Unlocked) return@withContext null

        val summariesResult = vaultRepository.observeSummaries().first()
        val summaries = (summariesResult as? VaultResult.Success)?.data ?: return@withContext null
        val loginSummaries = summaries.filter { it.type == VaultEntryType.LOGIN }
        val collected = ArrayList<AuthenticatorItem>(loginSummaries.size)
        var corruptedCount = 0

        for (batch in loginSummaries.chunked(BATCH_SIZE)) {
            if (!coroutineContext.isActive || lockManager.state.value !is LockState.Unlocked) {
                return@withContext closeCollected(collected)
            }
            val batchCorrupted = processBatchChunk(batch, collected)
            if (batchCorrupted < 0) {
                return@withContext closeCollected(collected)
            }
            corruptedCount += batchCorrupted
            yield()
        }

        if (lockManager.state.value !is LockState.Unlocked) {
            return@withContext closeCollected(collected)
        }

        BatchLoadOutcome(
            items = sortAuthenticatorItems(collected),
            corruptedCount = corruptedCount,
        )
    }

    private suspend fun processBatchChunk(
        batch: List<com.clipvault.app.features.vault.VaultEntrySummary>,
        collected: MutableList<AuthenticatorItem>,
    ): Int {
        var corruptedCount = 0
        for (summary in batch) {
            if (lockManager.state.value !is LockState.Unlocked) return -1
            when (val itemOutcome = loadSingleAccount(summary.id)) {
                is SingleLoadOutcome.Locked -> return -1
                is SingleLoadOutcome.Corrupted -> corruptedCount++
                is SingleLoadOutcome.Loaded -> collected.add(itemOutcome.item)
                is SingleLoadOutcome.Skipped -> Unit
            }
        }
        return corruptedCount
    }

    private fun closeCollected(collected: MutableList<AuthenticatorItem>): BatchLoadOutcome? {
        collected.forEach { it.handle.close() }
        return null
    }

    private suspend fun loadSingleAccount(entryId: Long): SingleLoadOutcome {
        return when (val entryRes = vaultRepository.getEntry(entryId, markUsed = false)) {
            is VaultResult.Success -> buildAccountFromEntry(entryRes.data)
            is VaultResult.Failure -> if (
                entryRes.error is VaultError.Corrupted ||
                entryRes.error is VaultError.UnsupportedPayloadVersion
            ) {
                SingleLoadOutcome.Corrupted
            } else {
                SingleLoadOutcome.Skipped
            }
            is VaultResult.Locked -> SingleLoadOutcome.Locked
            is VaultResult.NotFound -> SingleLoadOutcome.Skipped
        }
    }

    private fun buildAccountFromEntry(entry: com.clipvault.app.features.vault.VaultEntry): SingleLoadOutcome {
        val payload = entry.payload as? LoginPayload ?: return SingleLoadOutcome.Skipped
        val secret = payload.totpSecret?.takeIf { it.isNotBlank() } ?: return SingleLoadOutcome.Skipped
        val config = payload.totpConfig ?: TotpConfig()
        val handle = totpEngine.openHandle(secret, config).getOrNull() ?: return SingleLoadOutcome.Corrupted
        return SingleLoadOutcome.Loaded(
            AuthenticatorItem(
                entryId = entry.id,
                title = entry.title,
                username = payload.username,
                issuer = payload.totpIssuer,
                isFavorite = entry.isFavorite,
                config = config,
                handle = handle,
            ),
        )
    }

    private sealed interface SingleLoadOutcome {
        data class Loaded(val item: AuthenticatorItem) : SingleLoadOutcome
        data object Corrupted : SingleLoadOutcome
        data object Locked : SingleLoadOutcome
        data object Skipped : SingleLoadOutcome
    }

    private fun replaceLoadedItems(nextItems: List<AuthenticatorItem>) {
        synchronized(loadedItems) {
            loadedItems.forEach { it.handle.close() }
            loadedItems.clear()
            loadedItems.addAll(nextItems)
        }
    }

    private fun clearSensitiveMemory(markLocked: Boolean) {
        loadJob?.cancel()
        loadJob = null
        revealTimers.values.forEach { it.cancel() }
        revealTimers.clear()
        synchronized(loadedItems) {
            loadedItems.forEach { it.handle.close() }
            loadedItems.clear()
        }
        _uiState.update { state ->
            AuthenticatorUiState(
                isLoading = false,
                isLocked = markLocked,
                securitySettings = state.securitySettings,
                isAutoTimeEnabled = state.isAutoTimeEnabled,
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        clearSensitiveMemory(markLocked = false)
    }

    private data class BatchLoadOutcome(
        val items: List<AuthenticatorItem>,
        val corruptedCount: Int,
    )

    companion object {
        const val BATCH_SIZE: Int = 25
        const val REVEAL_TIMEOUT_MILLIS: Long = 30_000L
        private const val MARK_USED_DEBOUNCE_MILLIS: Long = 5_000L
    }
}
