package com.clipvault.app.features.health

import com.clipvault.app.data.local.HealthPreferences
import com.clipvault.app.di.ApplicationScope
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultError
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.features.vault.WifiPayload
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Result of a vault security scan execution.
 */
sealed interface HealthScanResult {
    data object Locked : HealthScanResult
    data class Progress(val scanned: Int, val total: Int) : HealthScanResult
    data class Success(val report: HealthReport) : HealthScanResult
}

/**
 * Contract for scanning unlocked vault credentials for security vulnerabilities.
 */
interface HealthScanner {
    val latestReport: StateFlow<HealthReport?>
    fun scanVault(): Flow<HealthScanResult>
    fun clearReport()
}

/**
 * Production implementation of [HealthScanner] executing batched scans on the Default dispatcher.
 */
@Singleton
class DefaultHealthScanner @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    private val healthAnalyzer: HealthAnalyzer,
    private val commonPasswordsRepository: CommonPasswordsRepository,
    private val healthPreferences: HealthPreferences,
    @param:ApplicationScope private val scope: CoroutineScope,
) : HealthScanner {

    private companion object {
        const val BATCH_SIZE = 25
    }

    private val _latestReport = MutableStateFlow<HealthReport?>(null)
    override val latestReport: StateFlow<HealthReport?> = _latestReport.asStateFlow()

    init {
        scope.launch {
            lockManager.state.collect { state ->
                if (state !is LockState.Unlocked) {
                    _latestReport.value = null
                }
            }
        }
    }

    override fun clearReport() {
        _latestReport.value = null
    }

    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
    override fun scanVault(): Flow<HealthScanResult> = flow {
        if (lockManager.state.value !is LockState.Unlocked) {
            emit(HealthScanResult.Locked)
            return@flow
        }

        val summariesResult = vaultRepository.observeSummaries().first()
        val allSummaries: List<VaultEntrySummary> = when (summariesResult) {
            is VaultResult.Success -> summariesResult.data
            else -> {
                emit(HealthScanResult.Locked)
                return@flow
            }
        }

        val targets = allSummaries.filter {
            it.type == VaultEntryType.LOGIN || it.type == VaultEntryType.WIFI
        }

        // Prune missing entry IDs from the ignore list in the background
        healthPreferences.pruneMissing(allSummaries.map { it.id }.toSet())

        val commonPasswords = commonPasswordsRepository.getCommonPasswords().getOrElse { emptySet() }
        val ignoredKeys = healthPreferences.ignoredIssuesFlow.first()
        val settings = healthPreferences.settingsFlow.first()

        if (targets.isEmpty()) {
            val emptyReport = healthAnalyzer.analyze(
                candidates = emptyList(),
                commonPasswords = commonPasswords,
                ignoredKeys = ignoredKeys,
                settings = settings,
            )
            _latestReport.value = emptyReport
            emit(HealthScanResult.Success(emptyReport))
            return@flow
        }

        emit(HealthScanResult.Progress(scanned = 0, total = targets.size))

        val candidates = ArrayList<CandidateHealthItem>(targets.size)
        var unreadableCount = 0
        var scannedSoFar = 0

        val chunks = targets.chunked(BATCH_SIZE)
        for (chunk in chunks) {
            if (!coroutineContext.isActive || lockManager.state.value !is LockState.Unlocked) {
                // Drop all intermediate data immediately on lock or cancellation
                candidates.clear()
                emit(HealthScanResult.Locked)
                return@flow
            }

            for (summary in chunk) {
                if (lockManager.state.value !is LockState.Unlocked) {
                    candidates.clear()
                    emit(HealthScanResult.Locked)
                    return@flow
                }

                when (val entryResult = vaultRepository.getEntry(summary.id, markUsed = false)) {
                    is VaultResult.Success -> {
                        toCandidateHealthItem(entryResult.data)?.let { candidates.add(it) }
                    }
                    is VaultResult.Failure -> {
                        if (entryResult.error is VaultError.Corrupted) {
                            unreadableCount++
                        }
                    }
                    is VaultResult.Locked -> {
                        candidates.clear()
                        emit(HealthScanResult.Locked)
                        return@flow
                    }
                    else -> { /* Not found */ }
                }

                scannedSoFar++
                emit(HealthScanResult.Progress(scanned = scannedSoFar, total = targets.size))
            }

            yield()
        }

        if (lockManager.state.value !is LockState.Unlocked) {
            candidates.clear()
            _latestReport.value = null
            emit(HealthScanResult.Locked)
            return@flow
        }

        val report = healthAnalyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
            ignoredKeys = ignoredKeys,
            settings = settings,
            unreadableCount = unreadableCount,
        )

        candidates.clear()
        _latestReport.value = report
        emit(HealthScanResult.Success(report))
    }.flowOn(Dispatchers.Default)

    private fun toCandidateHealthItem(entry: VaultEntry): CandidateHealthItem? {
        return when (entry.type) {
            VaultEntryType.LOGIN -> {
                val p = entry.payload as? LoginPayload
                CandidateHealthItem(
                    entryId = entry.id,
                    title = entry.title,
                    password = p?.password.orEmpty(),
                    urls = p?.urls.orEmpty(),
                    passwordChangedAt = p?.passwordChangedAt,
                    updatedAt = entry.updatedAt,
                    hasTotpSecret = !p?.totpSecret.isNullOrBlank(),
                    isWifi = false,
                    username = p?.username,
                )
            }
            VaultEntryType.WIFI -> {
                val p = entry.payload as? WifiPayload
                CandidateHealthItem(
                    entryId = entry.id,
                    title = entry.title,
                    password = p?.password.orEmpty(),
                    urls = emptyList(),
                    passwordChangedAt = p?.passwordChangedAt,
                    updatedAt = entry.updatedAt,
                    hasTotpSecret = false,
                    isWifi = true,
                    username = null,
                )
            }
            else -> null
        }
    }
}
