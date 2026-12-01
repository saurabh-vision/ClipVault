package com.clipvault.app.features.health

/**
 * Categorical type of security finding discovered in a vault credential.
 */
enum class IssueType {
    WEAK,
    COMMON,
    REUSED,
    DUPLICATE_ENTRY,
    OLD,
    INSECURE_URL,
    NO_TOTP,
}

/**
 * Severity ranking for security findings.
 */
enum class IssueSeverity {
    CRITICAL,
    WARNING,
    INFO,
}

/**
 * Non-secret, structural metadata describing a security issue.
 * Security notice: Passwords, plaintext fragments, and cryptographic hashes are NEVER stored here.
 */
data class IssueDetails(
    val groupSize: Int? = null,
    val ageDays: Int? = null,
    val isApproximateAge: Boolean = false,
    val insecureUrl: String? = null,
    val otherEntryTitles: List<String> = emptyList(),
)

/**
 * Security issue discovered during offline vault inspection.
 */
data class HealthIssue(
    val entryId: Long,
    val entryTitle: String,
    val type: IssueType,
    val severity: IssueSeverity,
    val details: IssueDetails = IssueDetails(),
) {
    val key: String get() = "$entryId:${type.name}"
}

/**
 * Aggregated offline health assessment for the unlocked vault.
 */
data class HealthReport(
    val score: Int?,
    val issues: List<HealthIssue>,
    val scannedCount: Int,
    val skippedCount: Int,
    val unreadableCount: Int = 0,
) {
    override fun toString(): String =
        "HealthReport(score=$score, issuesCount=${issues.size}, scannedCount=$scannedCount, " +
            "skippedCount=$skippedCount, unreadableCount=$unreadableCount)"
}

/**
 * User-configurable age thresholds before flagging old passwords.
 */
enum class OldPasswordThreshold(val days: Int) {
    DAY_90(90),
    DAY_180(180),
    YEAR_1(365),
    YEAR_2(730),
    NEVER(Int.MAX_VALUE);

    companion object {
        val DEFAULT = YEAR_1

        fun fromDays(days: Int): OldPasswordThreshold {
            return entries.firstOrNull { it.days == days } ?: DEFAULT
        }
    }
}

/**
 * Persisted preferences configuring vault health scan rules.
 */
data class HealthSettings(
    val oldPasswordThreshold: OldPasswordThreshold = OldPasswordThreshold.YEAR_1,
    val suggestTotp: Boolean = false,
)

/**
 * Active scan lifecycle state observed by UI components.
 */
sealed interface HealthScanState {
    data object Idle : HealthScanState
    data class Scanning(val scanned: Int, val total: Int) : HealthScanState
    data class Completed(val report: HealthReport) : HealthScanState
    data object Locked : HealthScanState
}

/**
 * Filter categories for issue presentation tabs/chips.
 */
enum class HealthIssueFilter {
    ALL,
    WEAK,
    COMMON,
    REUSED,
    OLD,
    INSECURE_URL,
    IGNORED,
}

