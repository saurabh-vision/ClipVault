package com.clipvault.app.features.keyboard

import app.cash.turbine.test
import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import com.clipvault.app.features.rules.ClipRule
import com.clipvault.app.features.rules.RuleAction
import com.clipvault.app.features.rules.RuleApplier
import com.clipvault.app.features.rules.RuleCondition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LargeClass")
class CaptureCoordinatorTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeClipboardSource: FakeClipboardSource
    private lateinit var fakePreferences: FakeCapturePreferences
    private lateinit var stateHolder: KeyboardStateHolder
    private lateinit var clipboardHelper: FakeClipboardHelper
    private lateinit var fakeDao: FakeClipDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var repository: DefaultClipRepository
    private lateinit var classifier: DefaultClipClassifier
    private lateinit var coordinator: CaptureCoordinator

    private val baseNow = 1_000_000_000L

    @Before
    fun setUp() {
        fakeClipboardSource = FakeClipboardSource()
        fakePreferences = FakeCapturePreferences()
        stateHolder = KeyboardStateHolder()
        clipboardHelper = FakeClipboardHelper()
        fakeDao = FakeClipDao()
        timeProvider = FakeTimeProvider(baseNow)
        classifier = DefaultClipClassifier()

        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = classifier,
            timeProvider = timeProvider,
            retentionPreferences = FakeRetentionPreferences(),
            ioDispatcher = testDispatcher,
        )

        coordinator = CaptureCoordinator(
            clipboardSource = fakeClipboardSource,
            capturePreferences = fakePreferences,
            keyboardStateHolder = stateHolder,
            clipboardHelper = clipboardHelper,
            clipRepository = repository,
            timeProvider = timeProvider,
            classifier = classifier,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun stepA_disabledCapture_dropsWithDisabledReason() {
        runTest(testDispatcher) {
        fakePreferences.setAutoCaptureEnabled(false)

        val result = coordinator.processClip(CapturedClip("Hello World"))
        assertEquals(CaptureEvent.Skipped(SkipReason.DISABLED), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepA_pausedCapture_dropsWithPausedReason() {
        runTest(testDispatcher) {
        fakePreferences.setPauseCaptureUntil(baseNow + 60_000L)

        val result = coordinator.processClip(CapturedClip("Hello World"))
        assertEquals(CaptureEvent.Skipped(SkipReason.PAUSED), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepA_pauseExpired_proceedsWithCapture() {
        runTest(testDispatcher) {
        fakePreferences.setPauseCaptureUntil(baseNow - 1000L)

        val result = coordinator.processClip(CapturedClip("Hello World"))
        assertTrue(result is CaptureEvent.Saved)
        assertEquals(1, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepB_ownWrite_dropsWithOwnWriteReason() {
        runTest(testDispatcher) {
        val text = "Copied by ClipVault"
        clipboardHelper.copy(text, isSensitive = false)

        val result = coordinator.processClip(CapturedClip(text))
        assertEquals(CaptureEvent.Skipped(SkipReason.OWN_WRITE), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepC_rapidDuplicateWithin1Second_dropsWithDebouncedReason() {
        runTest(testDispatcher) {
        val clip = CapturedClip("Debounce Test")

        val firstResult = coordinator.processClip(clip)
        assertTrue(firstResult is CaptureEvent.Saved)

        timeProvider.advanceTimeBy(500L)
        val debouncedResult = coordinator.processClip(clip)
        assertEquals(CaptureEvent.Skipped(SkipReason.DEBOUNCED), debouncedResult)
        assertEquals(1, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepC_duplicateAfter1Second_mergesAndBumpsCount() {
        runTest(testDispatcher) {
        val clip = CapturedClip("Debounce Test")

        val firstResult = coordinator.processClip(clip)
        assertTrue(firstResult is CaptureEvent.Saved)
        val originalId = (firstResult as CaptureEvent.Saved).clipId

        timeProvider.advanceTimeBy(1500L)
        val mergeResult = coordinator.processClip(clip)
        assertTrue(mergeResult is CaptureEvent.Merged)
        assertEquals(originalId, (mergeResult as CaptureEvent.Merged).clipId)

        val savedClip = fakeDao.getById(originalId)
        assertNotNull(savedClip)
        assertEquals(2, savedClip?.copyCount)
    }
    }

    @Test
    fun stepC_trashedDuplicateAfter1Second_revivesFromTrash() {
        runTest(testDispatcher) {
        val clip = CapturedClip("Revive Test")

        val firstResult = coordinator.processClip(clip)
        val id = (firstResult as CaptureEvent.Saved).clipId

        fakeDao.moveToTrash(listOf(id), baseNow + 100L)
        assertTrue(fakeDao.getById(id)?.deletedAt != null)

        timeProvider.advanceTimeBy(2000L)
        val mergeResult = coordinator.processClip(clip)
        assertTrue(mergeResult is CaptureEvent.Merged)

        val revivedClip = fakeDao.getById(id)
        assertNull(revivedClip?.deletedAt)
        assertEquals(2, revivedClip?.copyCount)
    }
    }

    @Test
    fun stepD_blankText_dropsWithBlankReason() {
        runTest(testDispatcher) {
        val result = coordinator.processClip(CapturedClip("   \n\t   "))
        assertEquals(CaptureEvent.Skipped(SkipReason.BLANK_OR_NON_TEXT), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepE_systemSensitive_dropsByDefault() {
        runTest(testDispatcher) {
        val sensitiveClip = CapturedClip(
            text = "secret password 123",
            isSensitiveFlag = true,
        )

        val result = coordinator.processClip(sensitiveClip)
        assertEquals(CaptureEvent.Skipped(SkipReason.SYSTEM_SENSITIVE), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepE_systemSensitive_savesWhenOptionEnabled() {
        runTest(testDispatcher) {
        fakePreferences.setSaveSystemSensitive(true)

        val sensitiveClip = CapturedClip(
            text = "secret password 123",
            isSensitiveFlag = true,
        )

        val result = coordinator.processClip(sensitiveClip)
        assertTrue(result is CaptureEvent.Saved)
        val saved = fakeDao.getById((result as CaptureEvent.Saved).clipId)
        assertNotNull(saved)
        assertTrue(saved?.isSensitive == true)
    }
    }

    @Test
    fun stepF_passwordField_dropsWithPasswordFieldReason() {
        runTest(testDispatcher) {
        stateHolder.updateContext(KeyboardInputContext(isPasswordField = true))

        val result = coordinator.processClip(CapturedClip("some password"))
        assertEquals(CaptureEvent.Skipped(SkipReason.PASSWORD_FIELD), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepF_incognitoField_dropsWhenSkipEnabled() {
        runTest(testDispatcher) {
        fakePreferences.setSkipIncognitoFields(true)
        stateHolder.updateContext(KeyboardInputContext(isIncognito = true))

        val result = coordinator.processClip(CapturedClip("private search query"))
        assertEquals(CaptureEvent.Skipped(SkipReason.INCOGNITO_FIELD), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepF_incognitoField_savesWhenSkipDisabled() {
        runTest(testDispatcher) {
        fakePreferences.setSkipIncognitoFields(false)
        stateHolder.updateContext(KeyboardInputContext(isIncognito = true))

        val result = coordinator.processClip(CapturedClip("private search query"))
        assertTrue(result is CaptureEvent.Saved)
        assertEquals(1, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepG_regexSensitive_dontSaveSetting_dropsWithSensitiveContentReason() {
        runTest(testDispatcher) {
        fakePreferences.setSensitiveHandling(SensitiveHandling.DONT_SAVE)
        val cardText = "4111 1111 1111 1111"

        val result = coordinator.processClip(CapturedClip(cardText))
        assertEquals(CaptureEvent.Skipped(SkipReason.SENSITIVE_CONTENT), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun stepG_regexSensitive_saveMaskedSetting_savesAsSensitive() {
        runTest(testDispatcher) {
        fakePreferences.setSensitiveHandling(SensitiveHandling.SAVE_MASKED)
        val cardText = "4111 1111 1111 1111"

        val result = coordinator.processClip(CapturedClip(cardText))
        assertTrue(result is CaptureEvent.Saved)

        val saved = fakeDao.getById((result as CaptureEvent.Saved).clipId)
        assertNotNull(saved)
        assertTrue(saved?.isSensitive == true)
    }
    }

    @Test
    fun stepH_normalText_savedWithNullSourcePackageAndKeyboardSource() {
        runTest(testDispatcher) {
        stateHolder.updateContext(KeyboardInputContext(sourcePackage = "com.some.active.app"))

        val result = coordinator.processClip(CapturedClip("https://example.com"))
        assertTrue(result is CaptureEvent.Saved)

        val saved = fakeDao.getById((result as CaptureEvent.Saved).clipId)
        assertNotNull(saved)
        assertEquals("https://example.com", saved?.content)
        assertEquals(ClipSource.KEYBOARD, saved?.source)
        assertEquals(null, saved?.sourcePackage)
    }
    }

    @Test
    fun eventsFlow_emitsCaptureEvents() {
        runTest(testDispatcher) {
        coordinator.captureEvents.test {
            val clip = CapturedClip("Event test text")
            coordinator.processClip(clip)

            val event = awaitItem()
            assertTrue(event is CaptureEvent.Saved)

            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun listenerSymmetry_registersAndUnregisters() {
        coordinator.startListening()
        assertEquals(1, fakeClipboardSource.registerCallCount)

        coordinator.startListening()
        assertEquals(1, fakeClipboardSource.registerCallCount)

        coordinator.stopListening()
        assertEquals(1, fakeClipboardSource.unregisterCallCount)
    }

    @Test
    fun catchUpRead_processesNewClip_dropsPreviouslyProcessedClip() {
        runTest(testDispatcher) {
        fakeClipboardSource.clipToReturn = CapturedClip("Catchup Clip")

        coordinator.performCatchUpRead()
        testScheduler.advanceUntilIdle()
        assertEquals(1, fakeDao.allClips.size)

        coordinator.performCatchUpRead()
        testScheduler.advanceUntilIdle()
        assertEquals(1, fakeDao.allClips.size)
    }
    }

    @Test
    fun excludedApp_skipsProcessClipAndCatchUpBeforeReadingClipboard() {
        runTest(testDispatcher) {
        var readCalls = 0
        val countingSource = object : ClipboardSource {
            override fun registerListener(listener: () -> Unit) = Unit
            override fun unregisterListener() = Unit
            override fun readCurrentClip(): CapturedClip? {
                readCalls++
                return CapturedClip("secret-from-excluded")
            }
        }
        val excludedCoordinator = CaptureCoordinator(
            clipboardSource = countingSource,
            capturePreferences = fakePreferences,
            keyboardStateHolder = stateHolder,
            clipboardHelper = clipboardHelper,
            clipRepository = repository,
            timeProvider = timeProvider,
            classifier = classifier,
            ioDispatcher = testDispatcher,
        )
        fakePreferences.addExcludedPackage("com.x8bit.bitwarden")
        stateHolder.updateContext(KeyboardInputContext(sourcePackage = "com.x8bit.bitwarden"))

        excludedCoordinator.performCatchUpRead()
        testScheduler.advanceUntilIdle()
        assertEquals(0, readCalls)
        assertEquals(0, fakeDao.allClips.size)

        val result = excludedCoordinator.processClip(CapturedClip("typed in bitwarden"))
        assertEquals(CaptureEvent.Skipped(SkipReason.EXCLUDED_APP), result)
        assertEquals(0, fakeDao.allClips.size)
    }
    }

    @Test
    fun ruleDontSave_skipsWithRuleReason_andKeepsSourcePackageNullWhenSaved() {
        runTest(testDispatcher) {
        val applierScope = CoroutineScope(SupervisorJob() + testDispatcher)
        try {
            val ruleApplier = RuleApplier(
                capturePreferences = fakePreferences,
                appScope = applierScope,
                ioDispatcher = testDispatcher,
            )
            val ruleCoordinator = CaptureCoordinator(
                clipboardSource = fakeClipboardSource,
                capturePreferences = fakePreferences,
                keyboardStateHolder = stateHolder,
                clipboardHelper = clipboardHelper,
                clipRepository = repository,
                timeProvider = timeProvider,
                classifier = classifier,
                ioDispatcher = testDispatcher,
                ruleApplier = ruleApplier,
            )
            fakePreferences.setRules(
                listOf(
                    ClipRule(
                        id = "skip-url",
                        name = "Skip URLs",
                        conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.URL))),
                        actions = listOf(RuleAction.DontSave),
                    ),
                ),
            )
            testScheduler.advanceUntilIdle()

            val skipped = ruleCoordinator.processClip(CapturedClip("https://secret.example.com"))
            assertEquals(CaptureEvent.Skipped(SkipReason.RULE), skipped)

            stateHolder.updateContext(KeyboardInputContext(sourcePackage = "com.allowed.app"))
            val saved = ruleCoordinator.processClip(CapturedClip("regular plain note"))
            assertTrue(saved is CaptureEvent.Saved)
            val stored = fakeDao.getById((saved as CaptureEvent.Saved).clipId)
            assertNull(stored?.sourcePackage)
        } finally {
            applierScope.cancel()
        }
    }
    }
}

