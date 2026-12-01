package com.clipvault.app.features.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.HealthPreferences
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Presentation state for the Vault Security Check screen.
 */
data class HealthUiState(
    val scanState: HealthScanState = HealthScanState.Idle,
    val selectedFilter: HealthIssueFilter = HealthIssueFilter.ALL,
    val report: HealthReport? = null,
    val filteredIssues: List<HealthIssue> = emptyList(),
    val activeIssuesCount: Int = 0,
    val ignoredIssuesCount: Int = 0,
    val issueCountsByFilter: Map<HealthIssueFilter, Int> = emptyMap(),
    val ignoredKeys: Set<String> = emptySet(),
    val lastIgnoredIssue: HealthIssue? = null,
    val isLocked: Boolean = false,
)

/**
 * ViewModel managing offline security audit orchestration, issue filtering, and dismissals.
 */
@Suppress("TooManyFunctions")
@HiltViewModel
class HealthViewModel @Inject constructor(
    private val healthScanner: HealthScanner,
    private val healthPreferences: HealthPreferences,
    private val healthAnalyzer: HealthAnalyzer,
    private val lockManager: LockManager,
) : ViewModel() {

    private val _scanState = MutableStateFlow<HealthScanState>(
        healthScanner.latestReport.value?.let { HealthScanState.Completed(it) } ?: HealthScanState.Idle,
    )
    private val _selectedFilter = MutableStateFlow(HealthIssueFilter.ALL)
    private val _lastIgnoredIssue = MutableStateFlow<HealthIssue?>(null)

    private var scanJob: Job? = null

    val uiState: StateFlow<HealthUiState> = combine(
        _scanState,
        _selectedFilter,
        _lastIgnoredIssue,
        healthPreferences.ignoredIssuesFlow,
    ) { scanState, filter, lastIgnored, ignoredKeys ->
        buildUiState(scanState, filter, lastIgnored, ignoredKeys)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HealthUiState(),
    )

    init {
        viewModelScope.launch {
            lockManager.state.collect { state ->
                if (state !is LockState.Unlocked) {
                    scanJob?.cancel()
                    _scanState.value = HealthScanState.Locked
                    _lastIgnoredIssue.value = null
                }
            }
        }

        if (lockManager.state.value is LockState.Unlocked && healthScanner.latestReport.value == null) {
            startScan()
        }
    }

    /**
     * Starts or restarts the vault credential scan.
     */
    fun startScan() {
        if (lockManager.state.value !is LockState.Unlocked) {
            _scanState.value = HealthScanState.Locked
            return
        }

        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _scanState.value = HealthScanState.Scanning(scanned = 0, total = 0)
            healthScanner.scanVault().collect { result ->
                when (result) {
                    is HealthScanResult.Progress -> {
                        _scanState.value = HealthScanState.Scanning(
                            scanned = result.scanned,
                            total = result.total,
                        )
                    }
                    is HealthScanResult.Success -> {
                        _scanState.value = HealthScanState.Completed(result.report)
                    }
                    is HealthScanResult.Locked -> {
                        _scanState.value = HealthScanState.Locked
                    }
                }
            }
        }
    }

    fun setFilter(filter: HealthIssueFilter) {
        _selectedFilter.value = filter
    }

    fun ignoreIssue(issue: HealthIssue) {
        viewModelScope.launch {
            _lastIgnoredIssue.value = issue
            healthPreferences.ignore(issue.entryId, issue.type)
        }
    }

    fun undoIgnore() {
        val issue = _lastIgnoredIssue.value ?: return
        viewModelScope.launch {
            healthPreferences.unignore(issue.entryId, issue.type)
            _lastIgnoredIssue.value = null
        }
    }

    fun unignore(issue: HealthIssue) {
        viewModelScope.launch {
            healthPreferences.unignore(issue.entryId, issue.type)
        }
    }

    fun clearAllIgnored() {
        viewModelScope.launch {
            healthPreferences.clearAllIgnored()
        }
    }

    fun clearLastIgnored() {
        _lastIgnoredIssue.value = null
    }

    fun onUserInteraction() {
        lockManager.onUserInteraction()
    }

    private fun buildUiState(
        scanState: HealthScanState,
        filter: HealthIssueFilter,
        lastIgnored: HealthIssue?,
        ignoredKeys: Set<String>,
    ): HealthUiState {
        if (scanState is HealthScanState.Locked) {
            return HealthUiState(
                scanState = HealthScanState.Locked,
                isLocked = true,
            )
        }

        val baseReport = (scanState as? HealthScanState.Completed)?.report
        if (baseReport == null) {
            return HealthUiState(
                scanState = scanState,
                selectedFilter = filter,
                lastIgnoredIssue = lastIgnored,
                ignoredKeys = ignoredKeys,
            )
        }

        val activeIssues = baseReport.issues.filter { it.key !in ignoredKeys }
        val ignoredIssues = baseReport.issues.filter { it.key in ignoredKeys }
        val effectiveScore = if (baseReport.scannedCount > 0) {
            healthAnalyzer.calculateScore(baseReport.scannedCount, activeIssues)
        } else {
            null
        }

        val effectiveReport = baseReport.copy(score = effectiveScore)
        val filteredIssues = filterIssues(activeIssues, ignoredIssues, filter)

        val counts = buildIssueCounts(activeIssues, ignoredIssues)

        return HealthUiState(
            scanState = HealthScanState.Completed(effectiveReport),
            selectedFilter = filter,
            report = effectiveReport,
            filteredIssues = filteredIssues,
            activeIssuesCount = activeIssues.size,
            ignoredIssuesCount = ignoredIssues.size,
            issueCountsByFilter = counts,
            ignoredKeys = ignoredKeys,
            lastIgnoredIssue = lastIgnored,
            isLocked = false,
        )
    }

    private fun filterIssues(
        activeIssues: List<HealthIssue>,
        ignoredIssues: List<HealthIssue>,
        filter: HealthIssueFilter,
    ): List<HealthIssue> {
        return when (filter) {
            HealthIssueFilter.ALL -> activeIssues
            HealthIssueFilter.WEAK -> activeIssues.filter { it.type == IssueType.WEAK }
            HealthIssueFilter.COMMON -> activeIssues.filter { it.type == IssueType.COMMON }
            HealthIssueFilter.REUSED -> activeIssues.filter {
                it.type == IssueType.REUSED || it.type == IssueType.DUPLICATE_ENTRY
            }
            HealthIssueFilter.OLD -> activeIssues.filter { it.type == IssueType.OLD }
            HealthIssueFilter.INSECURE_URL -> activeIssues.filter { it.type == IssueType.INSECURE_URL }
            HealthIssueFilter.IGNORED -> ignoredIssues
        }
    }

    private fun buildIssueCounts(
        activeIssues: List<HealthIssue>,
        ignoredIssues: List<HealthIssue>,
    ): Map<HealthIssueFilter, Int> {
        return mapOf(
            HealthIssueFilter.ALL to activeIssues.size,
            HealthIssueFilter.WEAK to activeIssues.count { it.type == IssueType.WEAK },
            HealthIssueFilter.COMMON to activeIssues.count { it.type == IssueType.COMMON },
            HealthIssueFilter.REUSED to activeIssues.count {
                it.type == IssueType.REUSED || it.type == IssueType.DUPLICATE_ENTRY
            },
            HealthIssueFilter.OLD to activeIssues.count { it.type == IssueType.OLD },
            HealthIssueFilter.INSECURE_URL to activeIssues.count { it.type == IssueType.INSECURE_URL },
            HealthIssueFilter.IGNORED to ignoredIssues.size,
        )
    }
}

