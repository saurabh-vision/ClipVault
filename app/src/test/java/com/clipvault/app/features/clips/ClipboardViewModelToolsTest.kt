package com.clipvault.app.features.clips

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.FakeSearchPreferences
import com.clipvault.app.data.local.FakeToolsPreferences
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.tools.LaunchResult
import com.clipvault.app.features.tools.RejectionReason
import com.clipvault.app.features.tools.SmartAction
import com.clipvault.app.features.tools.SmartActionLauncher
import com.clipvault.app.features.tools.SmartActionType
import com.clipvault.app.features.tools.SmartActions
import com.clipvault.app.features.tools.ToolsEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClipboardViewModelToolsTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeDao: FakeClipDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var fakeRetentionPreferences: FakeRetentionPreferences
    private lateinit var fakeSearchPreferences: FakeSearchPreferences
    private lateinit var fakeToolsPreferences: FakeToolsPreferences
    private lateinit var fakeClipboardHelper: FakeClipboardHelper
    private lateinit var fakeLauncher: RecordingSmartActionLauncher
    private lateinit var repository: DefaultClipRepository
    private lateinit var viewModel: ClipboardViewModel

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        timeProvider = FakeTimeProvider(1_000_000L)
        fakeRetentionPreferences = FakeRetentionPreferences()
        fakeSearchPreferences = FakeSearchPreferences()
        fakeToolsPreferences = FakeToolsPreferences()
        fakeClipboardHelper = FakeClipboardHelper()
        fakeLauncher = RecordingSmartActionLauncher()
        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = fakeRetentionPreferences,
            ioDispatcher = testDispatcher,
        )
        viewModel = ClipboardViewModel(
            clipRepository = repository,
            searchPreferences = fakeSearchPreferences,
            retentionPreferences = fakeRetentionPreferences,
            timeProvider = timeProvider,
            savedStateHandle = SavedStateHandle(),
            tickerFlow = flowOf(1_000_000L),
            toolsPreferences = fakeToolsPreferences,
            toolsEngine = ToolsEngine(testDispatcher),
            smartActionLauncher = fakeLauncher,
            clipboardHelper = fakeClipboardHelper,
        )
    }

    @Test
    fun smartAction_cleanUrlLaunchesAndDebouncesMarkUsed() {
        runTest(testDispatcher) {
        repository.saveClip("https://example.com/a?utm_source=x&id=9", ClipSource.MANUAL)
        fakeToolsPreferences.setStripTrackingOnOpen(true)

        viewModel.uiState.test {
            advanceUntilIdle()
            val clip = expectMostRecentItem().clips.single()
            val openAction = SmartActions.primaryActionFor(clip)!!

            viewModel.onSmartAction(clip, openAction)
            advanceUntilIdle()
            assertEquals(listOf("https://example.com/a?id=9"), fakeLauncher.openedUrls)
            assertEquals(1_000_000L, fakeDao.observeActive().first().single().lastUsedAt)

            // Within 5-second debounce window: markUsed should not update timestamp again
            timeProvider.advanceTimeBy(2_000L)
            viewModel.onSmartAction(clip, openAction)
            advanceUntilIdle()
            assertEquals(1_000_000L, fakeDao.observeActive().first().single().lastUsedAt)

            // Past 5-second debounce window: markUsed updates timestamp
            timeProvider.advanceTimeBy(4_000L)
            viewModel.onSmartAction(clip, openAction)
            advanceUntilIdle()
            assertEquals(1_006_000L, fakeDao.observeActive().first().single().lastUsedAt)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun smartAction_lookalikeLinkPromptsBeforeLaunching() {
        runTest(testDispatcher) {
        repository.saveClip("https://xn--pple-43d.com/login", ClipSource.MANUAL)

        viewModel.uiState.test {
            advanceUntilIdle()
            val clip = expectMostRecentItem().clips.single()
            val openAction = SmartActions.primaryActionFor(clip)!!

            viewModel.onSmartAction(clip, openAction)
            advanceUntilIdle()
            val withPending = expectMostRecentItem()
            assertNotNull(withPending.pendingLookalikeConfirm)
            assertTrue(fakeLauncher.openedUrls.isEmpty())

            viewModel.onDismissPendingLookalike()
            advanceUntilIdle()
            assertNull(expectMostRecentItem().pendingLookalikeConfirm)
            assertTrue(fakeLauncher.openedUrls.isEmpty())

            viewModel.onSmartAction(clip, openAction)
            advanceUntilIdle()
            viewModel.onConfirmPendingLookalike()
            advanceUntilIdle()
            assertEquals(listOf("https://xn--pple-43d.com/login"), fakeLauncher.openedUrls)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun smartAction_upiRequiresConfirmationAndSensitiveIsBlocked() {
        runTest(testDispatcher) {
        repository.saveClip("merchant@upi", ClipSource.MANUAL)
        val sensSave = repository.saveClip("https://secret.example/token", ClipSource.MANUAL)
        val sensId = (sensSave as SaveResult.Created).id
        val sensEntity = fakeDao.observeActive().first().first { it.id == sensId }
        fakeDao.insert(sensEntity.copy(isSensitive = true))

        viewModel.uiState.test {
            advanceUntilIdle()
            val clips = expectMostRecentItem().clips
            val upiClip = clips.first { it.content == "merchant@upi" }
            val sensClip = clips.first { it.id == sensId }

            viewModel.onSmartAction(
                sensClip,
                SmartAction(SmartActionType.OPEN_LINK, "https://secret.example/token"),
            )
            advanceUntilIdle()
            assertTrue(fakeLauncher.openedUrls.isEmpty())

            val upiAction = SmartActions.primaryActionFor(upiClip)!!
            viewModel.onSmartAction(upiClip, upiAction)
            advanceUntilIdle()
            val pendingState = expectMostRecentItem()
            assertNotNull(pendingState.pendingUpiConfirm)
            assertNull(pendingState.pendingUpiConfirm?.amount)
            assertTrue(fakeLauncher.openedUpis.isEmpty())

            viewModel.onConfirmPendingUpi()
            advanceUntilIdle()
            assertEquals(1, fakeLauncher.openedUpis.size)
            assertTrue(fakeLauncher.openedUpis.single().startsWith("upi://pay?"))
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun smartAction_noAppPropagatesErrorWithoutCrash() {
        runTest(testDispatcher) {
        fakeLauncher.nextResult = LaunchResult.NoApp
        repository.saveClip("+1 415 555 0100", ClipSource.MANUAL)

        viewModel.uiState.test {
            advanceUntilIdle()
            val clip = expectMostRecentItem().clips.single()
            viewModel.onSmartAction(clip, SmartActions.primaryActionFor(clip)!!)
            advanceUntilIdle()
            val msg = expectMostRecentItem().userMessage
            assertEquals(UiMessage.SmartActionError(LaunchResult.NoApp), msg)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun selectionActions_copyAllShareAndMergeSkipSensitiveAndSaveManual() {
        runTest(testDispatcher) {
        val c1 = (repository.saveClip("Alpha", ClipSource.MANUAL) as SaveResult.Created).id
        val c2 = (repository.saveClip("sk_test_secret_1234567890", ClipSource.MANUAL) as SaveResult.Created).id
        val sensEntity = fakeDao.observeActive().first().first { it.id == c2 }
        fakeDao.insert(sensEntity.copy(isSensitive = true))
        val c3 = (repository.saveClip("Gamma", ClipSource.MANUAL) as SaveResult.Created).id

        viewModel.uiState.test {
            advanceUntilIdle()
            viewModel.onToggleSelection(c1)
            viewModel.onToggleSelection(c2)
            viewModel.onToggleSelection(c3)
            advanceUntilIdle()

            viewModel.onCopyAllSelected()
            advanceUntilIdle()
            assertEquals("Alpha\nGamma", fakeClipboardHelper.lastCopiedText)
            val copiedState = expectMostRecentItem()
            assertEquals(UiMessage.CopiedCount(copiedCount = 2, skippedSensitiveCount = 1), copiedState.userMessage)

            viewModel.onUserMessageShown()
            viewModel.onToggleSelection(c1)
            viewModel.onToggleSelection(c3)
            advanceUntilIdle()
            val shareText = viewModel.prepareShareAllSelectedText()
            assertEquals("Alpha\nGamma", shareText)

            viewModel.onSaveMergedClip("Alpha | Gamma")
            advanceUntilIdle()
            val savedMerged = fakeDao.observeActive().first().first { it.content == "Alpha | Gamma" }
            assertEquals(ClipSource.MANUAL, savedMerged.source)
            assertEquals(UiMessage.MergedSaved, expectMostRecentItem().userMessage)

            viewModel.onSaveToolOutputAsNewClip("TRANSFORMED")
            advanceUntilIdle()
            val savedTool = fakeDao.observeActive().first().first { it.content == "TRANSFORMED" }
            assertEquals(ClipSource.MANUAL, savedTool.source)
            assertEquals(UiMessage.SavedAsNewClip, expectMostRecentItem().userMessage)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    private class RecordingSmartActionLauncher : SmartActionLauncher {
        var nextResult: LaunchResult = LaunchResult.Launched
        val openedUrls = mutableListOf<String>()
        val dialed = mutableListOf<String>()
        val smss = mutableListOf<String>()
        val emails = mutableListOf<String>()
        val openedUpis = mutableListOf<String>()
        val openedMaps = mutableListOf<String>()

        override fun openUrl(url: String): LaunchResult {
            if (nextResult != LaunchResult.Launched) return nextResult
            openedUrls.add(url)
            return LaunchResult.Launched
        }

        override fun dial(telUri: String): LaunchResult {
            if (nextResult != LaunchResult.Launched) return nextResult
            dialed.add(telUri)
            return LaunchResult.Launched
        }

        override fun sendSms(smsUri: String): LaunchResult {
            if (nextResult != LaunchResult.Launched) return nextResult
            smss.add(smsUri)
            return LaunchResult.Launched
        }

        override fun sendEmail(mailtoUri: String): LaunchResult {
            if (nextResult != LaunchResult.Launched) return nextResult
            emails.add(mailtoUri)
            return LaunchResult.Launched
        }

        override fun openUpi(upiUri: String): LaunchResult {
            if (nextResult != LaunchResult.Launched) return nextResult
            openedUpis.add(upiUri)
            return LaunchResult.Launched
        }

        override fun openMaps(geoUri: String): LaunchResult {
            if (nextResult != LaunchResult.Launched) return nextResult
            openedMaps.add(geoUri)
            return LaunchResult.Launched
        }

        override fun shareText(text: String): LaunchResult =
            if (text.isEmpty()) LaunchResult.Rejected(RejectionReason.INVALID_TARGET) else LaunchResult.Launched
    }
}
