package com.clipvault.app.features.clips

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.keyboard.CapturedClip
import com.clipvault.app.features.keyboard.FakeClipboardSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureClipboardUseCaseTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var clipboardSource: FakeClipboardSource
    private lateinit var capturePreferences: FakeCapturePreferences
    private lateinit var clipboardHelper: FakeClipboardHelper
    private lateinit var clipDao: FakeClipDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var repository: DefaultClipRepository
    private lateinit var useCase: CaptureClipboardUseCase

    @Before
    fun setUp() {
        clipboardSource = FakeClipboardSource()
        capturePreferences = FakeCapturePreferences()
        clipboardHelper = FakeClipboardHelper()
        clipDao = FakeClipDao()
        timeProvider = FakeTimeProvider(1_000_000_000L)
        repository = DefaultClipRepository(
            clipDao = clipDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = FakeRetentionPreferences(),
            ioDispatcher = testDispatcher,
        )
        useCase = CaptureClipboardUseCase(
            clipboardSource = clipboardSource,
            clipRepository = repository,
            capturePreferences = capturePreferences,
            clipboardHelper = clipboardHelper,
        )
    }

    @Test
    fun capture_emptyOrWhitespace_returnsSkippedEmpty() {
        runTest(testDispatcher) {
            clipboardSource.clipToReturn = null
            assertEquals(
                CaptureOutcome.Skipped(CaptureSkipReason.EMPTY),
                useCase.capture(),
            )

            clipboardSource.clipToReturn = CapturedClip(text = "   \n\t  ")
            assertEquals(
                CaptureOutcome.Skipped(CaptureSkipReason.EMPTY),
                useCase.capture(),
            )
            assertTrue(repository.observeActive().first().isEmpty())
        }
    }

    @Test
    fun capture_sensitiveClip_skippedWhenSaveSystemSensitiveFalse() {
        runTest(testDispatcher) {
            clipboardSource.clipToReturn = CapturedClip(
                text = "my-secret-password",
                isSensitiveFlag = true,
            )
            val result = useCase.capture()
            assertEquals(CaptureOutcome.Skipped(CaptureSkipReason.SENSITIVE), result)
            assertTrue(repository.observeActive().first().isEmpty())
        }
    }

    @Test
    fun capture_duplicateText_bumpsTimestampWithoutCreatingSecondRow() {
        runTest(testDispatcher) {
            clipboardSource.clipToReturn = CapturedClip(text = "Hello ClipVault")
            val first = useCase.capture() as CaptureOutcome.Saved
            assertFalse(first.isDuplicate)

            timeProvider.advanceTimeBy(5_000L)
            val second = useCase.capture() as CaptureOutcome.Saved
            assertTrue(second.isDuplicate)
            assertEquals(first.clipId, second.clipId)

            val savedClips = repository.observeActive().first()
            assertEquals(1, savedClips.size)
            assertEquals(1_000_005_000L, savedClips.first().updatedAt)
        }
    }

    @Test
    fun capture_classifiesOtpUrlPhoneEmailAndCapsLongText() {
        runTest(testDispatcher) {
            clipboardSource.clipToReturn = CapturedClip(text = "Your OTP is 482910")
            useCase.capture(ClipSource.MANUAL)

            clipboardSource.clipToReturn = CapturedClip(text = "https://example.com/docs")
            useCase.capture(ClipSource.MANUAL)

            clipboardSource.clipToReturn = CapturedClip(text = "+919876543210")
            useCase.capture(ClipSource.MANUAL)

            clipboardSource.clipToReturn = CapturedClip(text = "user@example.com")
            useCase.capture(ClipSource.MANUAL)

            val veryLongText = "a".repeat(ClipRepository.MAX_CONTENT_LENGTH + 500)
            clipboardSource.clipToReturn = CapturedClip(text = veryLongText)
            useCase.capture(ClipSource.MANUAL)

            val clips = repository.observeActive().first()
            assertEquals(5, clips.size)
            assertTrue(clips.any { it.type == ClipType.OTP })
            assertTrue(clips.any { it.type == ClipType.URL })
            assertTrue(clips.any { it.type == ClipType.PHONE })
            assertTrue(clips.any { it.type == ClipType.EMAIL })
            assertTrue(clips.any { it.content.length == ClipRepository.MAX_CONTENT_LENGTH })
        }
    }

    @Test
    fun capture_ownWrite_isSkipped() {
        runTest(testDispatcher) {
            val text = "Copied from ClipVault"
            clipboardHelper.copy(text, isSensitive = false)
            clipboardSource.clipToReturn = CapturedClip(text = text)

            val result = useCase.capture()
            assertEquals(CaptureOutcome.Skipped(CaptureSkipReason.OWN_WRITE), result)
            assertTrue(repository.observeActive().first().isEmpty())
        }
    }

    @Test
    fun capture_sensitiveAllowedWhenSettingEnabled() {
        runTest(testDispatcher) {
            capturePreferences = FakeCapturePreferences(
                initialSettings = CaptureSettings(saveSystemSensitive = true),
            )
            useCase = CaptureClipboardUseCase(
                clipboardSource = clipboardSource,
                clipRepository = repository,
                capturePreferences = capturePreferences,
                clipboardHelper = clipboardHelper,
            )
            clipboardSource.clipToReturn = CapturedClip(
                text = "sensitive-token-123",
                isSensitiveFlag = true,
            )

            val result = useCase.capture() as CaptureOutcome.Saved
            assertFalse(result.isDuplicate)
            val saved = repository.observeActive().first().single()
            assertTrue(saved.isSensitive)
        }
    }
}
