package com.clipvault.app.features.health

import com.clipvault.app.security.PassphraseQualityHelper
import com.clipvault.app.security.PassphraseStrength
import java.net.URI
import java.security.SecureRandom
import java.util.Arrays
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Input candidate item representing an unlocked vault credential for security health analysis.
 */
data class CandidateHealthItem(
    val entryId: Long,
    val title: String,
    val password: String,
    val urls: List<String> = emptyList(),
    val passwordChangedAt: Long? = null,
    val updatedAt: Long = 0L,
    val hasTotpSecret: Boolean = false,
    val isWifi: Boolean = false,
    val username: String? = null,
)

/**
 * Pure Kotlin security health analyzer evaluating passwords, reuse, age, and insecure protocols.
 */
@Suppress("TooManyFunctions")
@Singleton
class HealthAnalyzer @Inject constructor() {

    companion object {
        private const val HMAC_ALGO = "HmacSHA256"
        private const val HMAC_KEY_LENGTH = 32
        private const val MILLIS_PER_DAY = 1000L * 60 * 60 * 24

        // Leetspeak character mapping table
        private val LEET_MAP = mapOf(
            '@' to 'a', '4' to 'a',
            '3' to 'e',
            '1' to 'i', '!' to 'i',
            '0' to 'o',
            '$' to 's', '5' to 's',
            '7' to 't',
        )

        private val SUFFIX_CHARS = charArrayOf(
            '!', '@', '#', '$', '%', '&', '*', '?',
            '1', '2', '3', '4', '5', '6', '7', '8', '9', '0',
        )
        private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "::1", "[::1]")
    }

    /**
     * Executes security analysis over the provided candidate items.
     */
    fun analyze(
        candidates: List<CandidateHealthItem>,
        commonPasswords: Set<String>,
        ignoredKeys: Set<String> = emptySet(),
        settings: HealthSettings = HealthSettings(),
        currentTimeMs: Long = System.currentTimeMillis(),
        unreadableCount: Int = 0,
    ): HealthReport {
        var skippedCount = 0
        val activeCandidates = ArrayList<CandidateHealthItem>(candidates.size)

        for (item in candidates) {
            if (item.password.isBlank()) {
                skippedCount++
            } else {
                activeCandidates.add(item)
            }
        }

        if (activeCandidates.isEmpty()) {
            return HealthReport(
                score = null,
                issues = emptyList(),
                scannedCount = 0,
                skippedCount = skippedCount,
                unreadableCount = unreadableCount,
            )
        }

        val allIssues = ArrayList<HealthIssue>()

        // 1. Detect Duplicate Entries vs Reused Passwords
        detectDuplicatesAndReused(activeCandidates, allIssues)

        // 2. Individual Item Checks
        for (item in activeCandidates) {
            inspectCandidate(item, commonPasswords, settings, currentTimeMs, allIssues)
        }

        // Sort deterministically: severity desc, title asc, type asc
        allIssues.sortWith(
            compareBy<HealthIssue> { it.severity.ordinal }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.entryTitle }
                .thenBy { it.type.name },
        )

        // Calculate score excluding ignored issues
        val activeIssues = allIssues.filter { it.key !in ignoredKeys }
        val score = calculateScore(activeCandidates.size, activeIssues)

        return HealthReport(
            score = score,
            issues = allIssues,
            scannedCount = activeCandidates.size,
            skippedCount = skippedCount,
            unreadableCount = unreadableCount,
        )
    }

    private fun inspectCandidate(
        item: CandidateHealthItem,
        commonPasswords: Set<String>,
        settings: HealthSettings,
        currentTimeMs: Long,
        issues: MutableList<HealthIssue>,
    ) {
        checkWeakAndCommon(item, commonPasswords, issues)
        checkOldPassword(item, settings, currentTimeMs, issues)
        checkInsecureUrlAndTotp(item, settings, issues)
    }

    private fun checkWeakAndCommon(
        item: CandidateHealthItem,
        commonPasswords: Set<String>,
        issues: MutableList<HealthIssue>,
    ) {
        val evalResult = PassphraseQualityHelper.evaluate(item.password.toCharArray())
        if (evalResult.strength == PassphraseStrength.VERY_WEAK ||
            evalResult.strength == PassphraseStrength.WEAK
        ) {
            issues.add(
                HealthIssue(
                    entryId = item.entryId,
                    entryTitle = item.title,
                    type = IssueType.WEAK,
                    severity = IssueSeverity.CRITICAL,
                ),
            )
        }

        if (isCommonPassword(item.password, commonPasswords)) {
            issues.add(
                HealthIssue(
                    entryId = item.entryId,
                    entryTitle = item.title,
                    type = IssueType.COMMON,
                    severity = IssueSeverity.CRITICAL,
                ),
            )
        }
    }

    private fun checkOldPassword(
        item: CandidateHealthItem,
        settings: HealthSettings,
        currentTimeMs: Long,
        issues: MutableList<HealthIssue>,
    ) {
        if (settings.oldPasswordThreshold == OldPasswordThreshold.NEVER) return

        val effectiveTime = item.passwordChangedAt ?: item.updatedAt
        val isApproximate = item.passwordChangedAt == null
        val ageDays = ((currentTimeMs - effectiveTime).coerceAtLeast(0L) / MILLIS_PER_DAY).toInt()
        if (ageDays >= settings.oldPasswordThreshold.days) {
            issues.add(
                HealthIssue(
                    entryId = item.entryId,
                    entryTitle = item.title,
                    type = IssueType.OLD,
                    severity = IssueSeverity.WARNING,
                    details = IssueDetails(ageDays = ageDays, isApproximateAge = isApproximate),
                ),
            )
        }
    }

    private fun checkInsecureUrlAndTotp(
        item: CandidateHealthItem,
        settings: HealthSettings,
        issues: MutableList<HealthIssue>,
    ) {
        if (item.isWifi) return

        for (url in item.urls) {
            if (isInsecureHttpUrl(url)) {
                issues.add(
                    HealthIssue(
                        entryId = item.entryId,
                        entryTitle = item.title,
                        type = IssueType.INSECURE_URL,
                        severity = IssueSeverity.WARNING,
                        details = IssueDetails(insecureUrl = url),
                    ),
                )
                break
            }
        }

        if (settings.suggestTotp && item.urls.isNotEmpty() && !item.hasTotpSecret) {
            issues.add(
                HealthIssue(
                    entryId = item.entryId,
                    entryTitle = item.title,
                    type = IssueType.NO_TOTP,
                    severity = IssueSeverity.INFO,
                ),
            )
        }
    }

    private fun detectDuplicatesAndReused(
        candidates: List<CandidateHealthItem>,
        issues: MutableList<HealthIssue>,
    ) {
        val duplicates = findDuplicates(candidates, issues)
        findReused(candidates, duplicates, issues)
    }

    private fun findDuplicates(
        candidates: List<CandidateHealthItem>,
        issues: MutableList<HealthIssue>,
    ): Set<Long> {
        val duplicates = HashSet<Long>()
        val duplicateGroups = candidates.groupBy {
            Triple(it.title.lowercase(Locale.ROOT).trim(), it.username.orEmpty().trim(), it.password)
        }

        for ((_, group) in duplicateGroups) {
            if (group.size <= 1) continue
            for (i in 1 until group.size) {
                duplicates.add(group[i].entryId)
                issues.add(
                    HealthIssue(
                        entryId = group[i].entryId,
                        entryTitle = group[i].title,
                        type = IssueType.DUPLICATE_ENTRY,
                        severity = IssueSeverity.INFO,
                        details = IssueDetails(groupSize = group.size),
                    ),
                )
            }
        }
        return duplicates
    }

    private fun findReused(
        candidates: List<CandidateHealthItem>,
        duplicates: Set<Long>,
        issues: MutableList<HealthIssue>,
    ) {
        val reuseCandidates = candidates.filter { it.entryId !in duplicates }
        val hmacKey = ByteArray(HMAC_KEY_LENGTH).also { SecureRandom().nextBytes(it) }
        try {
            val mac = Mac.getInstance(HMAC_ALGO)
            mac.init(SecretKeySpec(hmacKey, HMAC_ALGO))

            val hmacMap = HashMap<String, MutableList<CandidateHealthItem>>()
            for (candidate in reuseCandidates) {
                val pwdBytes = candidate.password.toByteArray(Charsets.UTF_8)
                val hmacBytes = mac.doFinal(pwdBytes)
                Arrays.fill(pwdBytes, 0.toByte())

                val hmacHex = hmacBytes.joinToString("") { "%02x".format(it) }
                hmacMap.getOrPut(hmacHex) { ArrayList() }.add(candidate)
            }

            for ((_, group) in hmacMap) {
                if (group.size <= 1) continue
                for (entry in group) {
                    val otherTitles = group.filter { it.entryId != entry.entryId }.map { it.title }
                    issues.add(
                        HealthIssue(
                            entryId = entry.entryId,
                            entryTitle = entry.title,
                            type = IssueType.REUSED,
                            severity = IssueSeverity.WARNING,
                            details = IssueDetails(
                                groupSize = group.size,
                                otherEntryTitles = otherTitles,
                            ),
                        ),
                    )
                }
            }
        } finally {
            Arrays.fill(hmacKey, 0.toByte())
        }
    }

    /**
     * Determines whether [password] is present in [commonList] directly or via leetspeak/suffix variants.
     */
    fun isCommonPassword(password: String, commonList: Set<String>): Boolean {
        val lower = password.lowercase(Locale.ROOT)
        if (commonList.contains(lower)) return true

        // Check suffix stripping (e.g. "password123", "dragon!", "secret2026")
        var trimmed = lower
        while (trimmed.isNotEmpty() && trimmed.last() in SUFFIX_CHARS) {
            trimmed = trimmed.substring(0, trimmed.length - 1)
            if (trimmed.length >= 4 && commonList.contains(trimmed)) {
                return true
            }
        }

        // Check leetspeak substitution on raw lower or suffix-stripped root
        val candidatesToLeet = listOf(lower, trimmed).distinct()
        for (candidate in candidatesToLeet) {
            val leet = buildString(candidate.length) {
                for (char in candidate) {
                    append(LEET_MAP[char] ?: char)
                }
            }
            if (commonList.contains(leet)) return true

            var leetTrimmed = leet
            while (leetTrimmed.isNotEmpty() && leetTrimmed.last() in SUFFIX_CHARS) {
                leetTrimmed = leetTrimmed.substring(0, leetTrimmed.length - 1)
                if (leetTrimmed.length >= 4 && commonList.contains(leetTrimmed)) {
                    return true
                }
            }
        }

        return false
    }

    /**
     * Checks if a URL starts with unencrypted http:// and is not a private/local IP or domain.
     */
    fun isInsecureHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true)) return false

        val host = try {
            val uri = URI(trimmed)
            uri.host ?: extractHostFallback(trimmed)
        } catch (_: Exception) {
            extractHostFallback(trimmed)
        }

        val cleanHost = host.lowercase(Locale.ROOT).trim()

        if (cleanHost in LOCAL_HOSTS) {
            return false
        }
        if (cleanHost.endsWith(".local") || cleanHost.endsWith(".internal")) {
            return false
        }

        // Private IPv4 ranges
        if (isPrivateIp(cleanHost)) {
            return false
        }

        return true
    }

    private fun extractHostFallback(url: String): String {
        return url.removePrefix("http://")
            .removePrefix("HTTP://")
            .substringBefore('/')
            .substringBefore(':')
    }

    private fun isPrivateIp(host: String): Boolean {
        val parts = host.split(".")
        if (parts.size != 4) return false
        val octets = parts.mapNotNull { it.toIntOrNull() }
        if (octets.size != 4) return false

        val (o1, o2) = octets
        return when {
            o1 == 10 -> true // 10.0.0.0/8
            o1 == 172 && o2 in 16..31 -> true // 172.16.0.0/12
            o1 == 192 && o2 == 168 -> true // 192.168.0.0/16
            o1 == 169 && o2 == 254 -> true // 169.254.0.0/16 (link-local)
            else -> false
        }
    }

    /**
     * Computes vault health score (0..100) based on weighted issue severity normalized by scanned volume.
     */
    fun calculateScore(scannedCount: Int, issues: List<HealthIssue>): Int {
        if (scannedCount == 0) return 0
        if (issues.isEmpty()) return 100

        var penaltyPoints = 0.0
        for (issue in issues) {
            penaltyPoints += when (issue.severity) {
                IssueSeverity.CRITICAL -> 25.0
                IssueSeverity.WARNING -> 12.0
                IssueSeverity.INFO -> 4.0
            }
        }

        val impact = penaltyPoints / scannedCount
        val deduction = (impact * 2.5).roundToInt()
        return (100 - deduction).coerceIn(0, 100)
    }
}
