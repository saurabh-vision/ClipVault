package com.clipvault.app.features.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HealthAnalyzerTest {

    private lateinit var analyzer: HealthAnalyzer
    private val commonPasswords = setOf("password", "123456", "qwerty", "admin", "welcome", "monkey")

    @Before
    fun setUp() {
        analyzer = HealthAnalyzer()
    }

    @Test
    fun analyze_emptyCandidates_returnsNullScoreAndZeroCounts() {
        val report = analyzer.analyze(
            candidates = emptyList(),
            commonPasswords = commonPasswords,
        )

        assertNull(report.score)
        assertEquals(0, report.scannedCount)
        assertEquals(0, report.skippedCount)
        assertTrue(report.issues.isEmpty())
    }

    @Test
    fun analyze_blankPasswords_areSkipped() {
        val candidates = listOf(
            CandidateHealthItem(entryId = 1L, title = "Empty", password = ""),
            CandidateHealthItem(entryId = 2L, title = "Spaces", password = "   "),
        )
        val report = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
        )

        assertNull(report.score)
        assertEquals(0, report.scannedCount)
        assertEquals(2, report.skippedCount)
    }

    @Test
    fun analyze_weakPassword_flagsWeakIssue() {
        val candidates = listOf(
            CandidateHealthItem(entryId = 1L, title = "Site", password = "short"),
        )
        val report = analyzer.analyze(
            candidates = candidates,
            commonPasswords = emptySet(),
        )

        val weakIssue = report.issues.firstOrNull { it.type == IssueType.WEAK }
        assertNotNull(weakIssue)
        assertEquals(IssueSeverity.CRITICAL, weakIssue?.severity)
        assertEquals(1L, weakIssue?.entryId)
    }

    @Test
    fun analyze_commonPassword_flagsCommonDirectAndLeetspeak() {
        val candidates = listOf(
            CandidateHealthItem(entryId = 1L, title = "Direct", password = "password"),
            CandidateHealthItem(entryId = 2L, title = "LeetSuffix", password = "p@ssword!123"),
        )
        val report = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
        )

        val commonIssues = report.issues.filter { it.type == IssueType.COMMON }
        assertEquals(2, commonIssues.size)
        assertTrue(commonIssues.any { it.entryId == 1L })
        assertTrue(commonIssues.any { it.entryId == 2L })
    }

    @Test
    fun analyze_reusedPassword_flagsReusedAndProvidesOtherTitles() {
        val candidates = listOf(
            CandidateHealthItem(entryId = 1L, title = "Email", username = "userA", password = "SuperSecretComplexPw9!"),
            CandidateHealthItem(entryId = 2L, title = "Bank", username = "userB", password = "SuperSecretComplexPw9!"),
            CandidateHealthItem(entryId = 3L, title = "Work", username = "userC", password = "SuperSecretComplexPw9!"),
        )
        val report = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
        )

        val reusedIssues = report.issues.filter { it.type == IssueType.REUSED }
        assertEquals(3, reusedIssues.size)
        for (issue in reusedIssues) {
            assertEquals(3, issue.details.groupSize)
            assertEquals(2, issue.details.otherEntryTitles.size)
        }
    }

    @Test
    fun analyze_duplicateEntries_flaggedAsDuplicateAndExcludedFromReused() {
        val candidates = listOf(
            CandidateHealthItem(
                entryId = 1L,
                title = "GitHub",
                username = "dev@example.com",
                password = "ComplexPassword123#",
            ),
            CandidateHealthItem(
                entryId = 2L,
                title = "github ",
                username = "dev@example.com",
                password = "ComplexPassword123#",
            ),
        )
        val report = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
        )

        val duplicates = report.issues.filter { it.type == IssueType.DUPLICATE_ENTRY }
        val reused = report.issues.filter { it.type == IssueType.REUSED }

        assertEquals(1, duplicates.size)
        assertEquals(2L, duplicates.first().entryId)
        assertEquals(IssueSeverity.INFO, duplicates.first().severity)
        assertTrue(reused.isEmpty())
    }

    @Test
    fun analyze_oldPassword_flagsWhenThresholdExceeded() {
        val now = 1_000_000_000_000L
        val millisPerDay = 1000L * 60 * 60 * 24
        val candidates = listOf(
            // Explicit passwordChangedAt 400 days old
            CandidateHealthItem(
                entryId = 1L,
                title = "OldExplicit",
                password = "ComplexPassword123#",
                passwordChangedAt = now - (400L * millisPerDay),
                updatedAt = now - (10L * millisPerDay),
            ),
            // Fallback to updatedAt 400 days old (approximate)
            CandidateHealthItem(
                entryId = 2L,
                title = "OldApprox",
                password = "ComplexPassword123#",
                passwordChangedAt = null,
                updatedAt = now - (400L * millisPerDay),
            ),
            // Fresh password
            CandidateHealthItem(
                entryId = 3L,
                title = "Fresh",
                password = "ComplexPassword123#",
                passwordChangedAt = now - (10L * millisPerDay),
            ),
        )

        val report = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
            settings = HealthSettings(oldPasswordThreshold = OldPasswordThreshold.YEAR_1),
            currentTimeMs = now,
        )

        val oldIssues = report.issues.filter { it.type == IssueType.OLD }
        assertEquals(2, oldIssues.size)

        val explicitIssue = oldIssues.first { it.entryId == 1L }
        assertFalse(explicitIssue.details.isApproximateAge)
        assertEquals(400, explicitIssue.details.ageDays)

        val approxIssue = oldIssues.first { it.entryId == 2L }
        assertTrue(approxIssue.details.isApproximateAge)
        assertEquals(400, approxIssue.details.ageDays)
    }

    @Test
    fun analyze_insecureUrl_flagsHttpExcludingLocalAndPrivate() {
        val candidates = listOf(
            CandidateHealthItem(
                entryId = 1L,
                title = "InsecureSite",
                password = "ComplexPassword123#",
                urls = listOf("http://insecure-login.com/auth"),
            ),
            CandidateHealthItem(
                entryId = 2L,
                title = "LocalhostSite",
                password = "ComplexPassword123#",
                urls = listOf("http://localhost:8080", "http://127.0.0.1/admin", "http://192.168.1.10"),
            ),
            CandidateHealthItem(
                entryId = 3L,
                title = "HttpsSite",
                password = "ComplexPassword123#",
                urls = listOf("https://secure.example.com"),
            ),
            CandidateHealthItem(
                entryId = 4L,
                title = "WifiNetwork",
                password = "ComplexPassword123#",
                urls = listOf("http://insecure-login.com"),
                isWifi = true,
            ),
        )

        val report = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
        )

        val insecureIssues = report.issues.filter { it.type == IssueType.INSECURE_URL }
        assertEquals(1, insecureIssues.size)
        assertEquals(1L, insecureIssues.first().entryId)
    }

    @Test
    fun analyze_suggestTotp_flagsWhenEnabledAndUrlPresentWithoutSecret() {
        val candidates = listOf(
            CandidateHealthItem(
                entryId = 1L,
                title = "MissingTotp",
                password = "ComplexPassword123#",
                urls = listOf("https://github.com"),
                hasTotpSecret = false,
            ),
            CandidateHealthItem(
                entryId = 2L,
                title = "HasTotp",
                password = "ComplexPassword123#",
                urls = listOf("https://gitlab.com"),
                hasTotpSecret = true,
            ),
        )

        val reportDisabled = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
            settings = HealthSettings(suggestTotp = false),
        )
        assertFalse(reportDisabled.issues.any { it.type == IssueType.NO_TOTP })

        val reportEnabled = analyzer.analyze(
            candidates = candidates,
            commonPasswords = commonPasswords,
            settings = HealthSettings(suggestTotp = true),
        )
        val totpIssues = reportEnabled.issues.filter { it.type == IssueType.NO_TOTP }
        assertEquals(1, totpIssues.size)
        assertEquals(1L, totpIssues.first().entryId)
    }

    @Test
    fun analyze_ignoredKeys_excludesFromScoreCalculation() {
        val candidates = listOf(
            CandidateHealthItem(entryId = 1L, title = "Weak1", password = "abc"),
            CandidateHealthItem(entryId = 2L, title = "Weak2", password = "def"),
        )
        val settings = HealthSettings(oldPasswordThreshold = OldPasswordThreshold.NEVER)

        val reportUnfiltered = analyzer.analyze(
            candidates = candidates,
            commonPasswords = emptySet(),
            ignoredKeys = emptySet(),
            settings = settings,
        )

        val reportFiltered = analyzer.analyze(
            candidates = candidates,
            commonPasswords = emptySet(),
            ignoredKeys = setOf("1:WEAK"),
            settings = settings,
        )

        // All issues still returned in report
        assertEquals(2, reportFiltered.issues.size)
        // Filtered report has a higher score because one penalty was ignored
        assertTrue((reportFiltered.score ?: 0) > (reportUnfiltered.score ?: 0))
    }

    @Test
    fun calculateScore_computesExpectedScores() {
        assertEquals(100, analyzer.calculateScore(10, emptyList()))
        assertEquals(0, analyzer.calculateScore(0, emptyList()))

        val singleCritical = listOf(
            HealthIssue(1L, "T", IssueType.WEAK, IssueSeverity.CRITICAL),
        )
        // scannedCount = 1: penalty = 25. impact = 25. deduction = round(25 * 2.5) = 63. score = 37
        assertEquals(37, analyzer.calculateScore(1, singleCritical))

        // scannedCount = 10: penalty = 25. impact = 2.5. deduction = round(2.5 * 2.5) = 6. score = 94
        assertEquals(94, analyzer.calculateScore(10, singleCritical))
    }

    @Test
    fun report_toString_redactsSensitiveContents() {
        val report = HealthReport(
            score = 85,
            issues = listOf(
                HealthIssue(1L, "SecretTitle", IssueType.WEAK, IssueSeverity.CRITICAL),
            ),
            scannedCount = 10,
            skippedCount = 2,
            unreadableCount = 0,
        )

        val str = report.toString()
        assertTrue(str.contains("score=85"))
        assertTrue(str.contains("issuesCount=1"))
        assertFalse(str.contains("SecretTitle"))
    }
}

