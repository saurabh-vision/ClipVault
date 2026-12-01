package com.clipvault.app.features.health

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeHealthPreferences
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class HealthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var lockManager: LockManager
    private lateinit var fakePreferences: FakeHealthPreferences
    private lateinit var fakeScanner: FakeHealthScanner
    private lateinit var analyzer: HealthAnalyzer
    private lateinit var testScope: TestScope

    private val sampleReport = HealthReport(
        score = 80,
        issues = listOf(
            HealthIssue(
                entryId = 1L,
                entryTitle = "Weak Site",
                type = IssueType.WEAK,
                severity = IssueSeverity.CRITICAL,
            ),
            HealthIssue(
                entryId = 2L,
                entryTitle = "Common Site",
                type = IssueType.COMMON,
                severity = IssueSeverity.CRITICAL,
            ),
            HealthIssue(
                entryId = 3L,
                entryTitle = "Old Site",
                type = IssueType.OLD,
                severity = IssueSeverity.WARNING,
            ),
            HealthIssue(
                entryId = 4L,
                entryTitle = "Http Site",
                type = IssueType.INSECURE_URL,
                severity = IssueSeverity.WARNING,
            ),
        ),
        scannedCount = 10,
        skippedCount = 0,
    )

    @Before
    fun setUp() {
        val tempDir = tempFolder.newFolder("health_viewmodel_test")
        val timeProvider = FakeTimeProvider()
        val fakeSecurityPreferences = FakeSecurityPreferences()
        val fakeKeystore = FakeKeystoreProvider()
        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = cipher,
            keyDerivation = keyDeriv,
            attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider),
            secureRandom = SecureRandom(),
        )

        testScope = TestScope(testDispatcher)
        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = testScope,
            ioDispatcher = testDispatcher,
        )

        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))

        fakePreferences = FakeHealthPreferences()
        fakeScanner = FakeHealthScanner(initialReport = sampleReport)
        analyzer = HealthAnalyzer()
    }

    private fun createViewModel(): HealthViewModel {
        return HealthViewModel(
            healthScanner = fakeScanner,
            healthPreferences = fakePreferences,
            healthAnalyzer = analyzer,
            lockManager = lockManager,
        )
    }

    @Test
    fun uiState_initializesWithCompletedReportAndCounts() {
        runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            var state = awaitItem()
            if (state.scanState is HealthScanState.Idle) {
                state = awaitItem()
            }
            assertTrue(state.scanState is HealthScanState.Completed)
            assertEquals(4, state.activeIssuesCount)
            assertEquals(0, state.ignoredIssuesCount)
            assertEquals(4, state.filteredIssues.size)
            assertFalse(state.isLocked)
        }
    }
    }

    @Test
    fun setFilter_updatesFilteredIssues() {
        runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            var initial = awaitItem()
            if (initial.filteredIssues.isEmpty()) {
                initial = awaitItem()
            }

            viewModel.setFilter(HealthIssueFilter.WEAK)
            val weakState = awaitItem()
            assertEquals(HealthIssueFilter.WEAK, weakState.selectedFilter)
            assertEquals(1, weakState.filteredIssues.size)
            assertEquals(IssueType.WEAK, weakState.filteredIssues.first().type)

            viewModel.setFilter(HealthIssueFilter.OLD)
            val oldState = awaitItem()
            assertEquals(HealthIssueFilter.OLD, oldState.selectedFilter)
            assertEquals(1, oldState.filteredIssues.size)
            assertEquals(IssueType.OLD, oldState.filteredIssues.first().type)
        }
    }
    }

    @Test
    fun ignoreIssue_andUndoIgnore_updatesPreferencesAndRecalculatesScore() {
        runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            var initial = awaitItem()
            if (initial.filteredIssues.isEmpty()) {
                initial = awaitItem()
            }
            val initialScore = initial.report?.score ?: 0
            val weakIssue = initial.filteredIssues.first { it.type == IssueType.WEAK }

            viewModel.ignoreIssue(weakIssue)

            val ignoredState = awaitItem()
            assertEquals(3, ignoredState.activeIssuesCount)
            assertEquals(1, ignoredState.ignoredIssuesCount)
            assertEquals(weakIssue, ignoredState.lastIgnoredIssue)
            // Score should increase when critical issue is ignored
            assertTrue((ignoredState.report?.score ?: 0) > initialScore)

            // Verify in IGNORED filter
            viewModel.setFilter(HealthIssueFilter.IGNORED)
            val ignoredFilterState = awaitItem()
            assertEquals(1, ignoredFilterState.filteredIssues.size)
            assertEquals(weakIssue.entryId, ignoredFilterState.filteredIssues.first().entryId)

            // Undo ignore
            viewModel.undoIgnore()
            val restoredState = awaitItem()
            assertNull(restoredState.lastIgnoredIssue)
            // Filter is still IGNORED, so filtered list is now empty
            assertTrue(restoredState.filteredIssues.isEmpty())
            assertEquals(4, restoredState.activeIssuesCount)
        }
    }
    }

    @Test
    fun lockManager_whenLocked_transitionsToLockedState() {
        runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.uiState.test {
            var initial = awaitItem()
            if (initial.scanState is HealthScanState.Idle) {
                initial = awaitItem()
            }

            lockManager.lock()
            testDispatcher.scheduler.advanceUntilIdle()

            val lockedState = awaitItem()
            assertTrue(lockedState.isLocked)
            assertEquals(HealthScanState.Locked, lockedState.scanState)
        }
    }
    }
}

