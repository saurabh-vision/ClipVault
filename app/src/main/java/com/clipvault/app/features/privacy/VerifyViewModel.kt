package com.clipvault.app.features.privacy

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.AppDatabase
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.migration.DatabaseHeaderDetector
import com.clipvault.app.data.local.migration.DatabaseHeaderType
import com.clipvault.app.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject

@HiltViewModel
class VerifyViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val packageInspector: PackageInspector,
    private val databaseProvider: DatabaseProvider,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VerifyUiState())
    val uiState: StateFlow<VerifyUiState> = _uiState.asStateFlow()

    private var checksumJob: Job? = null

    init {
        loadData()
        observeDatabaseState()
    }

    fun loadData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }

            val snapshot = withContext(ioDispatcher) {
                packageInspector.getSnapshot()
            }

            val (hasReport, isClean, depList) = withContext(ioDispatcher) {
                loadDependencyReport()
            }

            val headerType = withContext(ioDispatcher) {
                val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
                DatabaseHeaderDetector.detect(dbFile)
            }

            val dbState = databaseProvider.state.value

            val checks = PrivacyCheckEvaluator.evaluate(
                snapshot = snapshot,
                databaseState = dbState,
                dbHeaderType = headerType,
                hasDependencyReport = hasReport,
                isDependencyReportClean = isClean,
                dependencyCount = depList.size,
            )
            val summary = PrivacyCheckEvaluator.computeSummary(checks)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    snapshot = snapshot,
                    checks = checks,
                    summary = summary,
                    dependencies = depList,
                )
            }
        }
    }

    private fun observeDatabaseState() {
        viewModelScope.launch {
            databaseProvider.state.collect { dbState ->
                val currentSnapshot = _uiState.value.snapshot ?: return@collect
                val headerType = withContext(ioDispatcher) {
                    val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
                    DatabaseHeaderDetector.detect(dbFile)
                }
                val deps = _uiState.value.dependencies
                val checks = PrivacyCheckEvaluator.evaluate(
                    snapshot = currentSnapshot,
                    databaseState = dbState,
                    dbHeaderType = headerType,
                    hasDependencyReport = deps.isNotEmpty(),
                    isDependencyReportClean = deps.none { TrackerDenylist.isDenylisted(it) },
                    dependencyCount = deps.size,
                )
                val summary = PrivacyCheckEvaluator.computeSummary(checks)
                _uiState.update {
                    it.copy(checks = checks, summary = summary)
                }
            }
        }
    }

    fun calculateChecksum() {
        val snapshot = _uiState.value.snapshot ?: return
        checksumJob?.cancel()
        checksumJob = viewModelScope.launch {
            packageInspector.calculateApkChecksum(snapshot.sourceDir).collect { state ->
                _uiState.update { it.copy(checksumState = state) }
            }
        }
    }

    fun cancelChecksum() {
        checksumJob?.cancel()
        checksumJob = null
        _uiState.update { it.copy(checksumState = ChecksumState.Idle) }
    }

    fun runNetworkSelfTest() {
        if (_uiState.value.isRunningSelfTest) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningSelfTest = true) }
            val result = NetworkSelfTest.execute(ioDispatcher)
            _uiState.update { it.copy(isRunningSelfTest = false, selfTestResult = result) }
        }
    }

    fun toggleCheckExpanded(checkId: String) {
        _uiState.update { current ->
            val set = current.expandedCheckIds.toMutableSet()
            if (set.contains(checkId)) {
                set.remove(checkId)
            } else {
                set.add(checkId)
            }
            current.copy(expandedCheckIds = set)
        }
    }

    fun setShowingDependencySheet(show: Boolean) {
        _uiState.update { it.copy(isShowingDependencySheet = show) }
    }

    fun setDependencySearchQuery(query: String) {
        _uiState.update { it.copy(dependencySearchQuery = query) }
    }

    private fun loadDependencyReport(): Triple<Boolean, Boolean, List<String>> {
        return try {
            context.assets.open("dependencies.txt").use { input ->
                val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
                val list = reader.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toList()
                val isClean = list.none { TrackerDenylist.isDenylisted(it) }
                Triple(true, isClean, list)
            }
        } catch (_: Exception) {
            Triple(false, true, emptyList())
        }
    }
}

