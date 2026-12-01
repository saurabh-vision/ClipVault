package com.clipvault.app.features.privacy

import androidx.compose.runtime.Immutable

/**
 * UI state for the "Verify it yourself" verification and audit screen.
 */
@Immutable
data class VerifyUiState(
    val isLoading: Boolean = true,
    val snapshot: PackageSnapshot? = null,
    val checks: List<PrivacyCheck> = emptyList(),
    val summary: OverallCheckSummary? = null,
    val checksumState: ChecksumState = ChecksumState.Idle,
    val selfTestResult: NetworkSelfTestResult? = null,
    val isRunningSelfTest: Boolean = false,
    val dependencies: List<String> = emptyList(),
    val isShowingDependencySheet: Boolean = false,
    val dependencySearchQuery: String = "",
    val expandedCheckIds: Set<String> = emptySet(),
)

