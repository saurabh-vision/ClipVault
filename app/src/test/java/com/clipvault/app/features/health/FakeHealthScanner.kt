package com.clipvault.app.features.health

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow

/**
 * Fake test implementation of [HealthScanner] for unit tests.
 */
class FakeHealthScanner(
    initialReport: HealthReport? = null,
) : HealthScanner {

    private val _latestReport = MutableStateFlow<HealthReport?>(initialReport)
    override val latestReport: StateFlow<HealthReport?> = _latestReport.asStateFlow()

    var scanResult: HealthScanResult = initialReport?.let { HealthScanResult.Success(it) }
        ?: HealthScanResult.Success(
            HealthReport(
                score = 100,
                issues = emptyList(),
                scannedCount = 0,
                skippedCount = 0,
            ),
        )

    override fun scanVault(): Flow<HealthScanResult> = flow {
        if (scanResult is HealthScanResult.Success) {
            _latestReport.value = (scanResult as HealthScanResult.Success).report
        } else if (scanResult is HealthScanResult.Locked) {
            _latestReport.value = null
        }
        emit(scanResult)
    }

    override fun clearReport() {
        _latestReport.value = null
    }

    fun setReport(report: HealthReport?) {
        _latestReport.value = report
        if (report != null) {
            scanResult = HealthScanResult.Success(report)
        }
    }
}

