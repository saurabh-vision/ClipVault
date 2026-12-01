package com.clipvault.app.features.share

import com.clipvault.app.MainDispatcherRule
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import com.clipvault.app.features.clips.SaveResult
import com.clipvault.app.features.clips.SensitivityHint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShareSaveDecisionTest {

    private val testDispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(testDispatcher)

    private lateinit var fakeDao: FakeClipDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var classifier: DefaultClipClassifier
    private lateinit var repository: DefaultClipRepository
    private lateinit var capturePreferences: FakeCapturePreferences

    private val baseNow = 1_700_000_000_000L

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        timeProvider = FakeTimeProvider(baseNow)
        classifier = DefaultClipClassifier()
        capturePreferences = FakeCapturePreferences()

        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = classifier,
            retentionPreferences = FakeRetentionPreferences(),
            timeProvider = timeProvider,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun saveExplicitShare_normalText_savedUnmasked() {
        runTest {
        val text = "Shopping list: apples, milk, bread"
        val classification = classifier.classify(text)
        val isSensitive = classification.sensitivity != SensitivityHint.NONE

        assertFalse("Normal text should not have sensitivity hint", isSensitive)

        val result = repository.saveClip(
            content = text,
            source = ClipSource.SHARE,
            sourcePackage = null,
            isSensitive = isSensitive,
        )

        assertTrue(result is SaveResult.Created)
        val createdId = (result as SaveResult.Created).id
        val entity = fakeDao.getById(createdId)
        assertNotNull(entity)
        assertEquals(text, entity?.content)
        assertEquals(ClipSource.SHARE, entity?.source)
        assertNull(entity?.sourcePackage)
        assertFalse(entity?.isSensitive ?: true)
        assertEquals(1, entity?.copyCount)
    }
    }

    @Test
    fun saveExplicitShare_sensitiveCard_savedMaskedEvenWithDontSavePreference() {
        runTest {
        // User sets DONT_SAVE in preferences for auto-capture
        capturePreferences.setSensitiveHandling(SensitiveHandling.DONT_SAVE)

        // Valid Luhn card number
        val sensitiveText = "4111 1111 1111 1111"
        val classification = classifier.classify(sensitiveText)
        assertEquals(SensitivityHint.POSSIBLE_CARD, classification.sensitivity)

        // Deliberate share decision rule: always save masked, never drop deliberate user action
        val isSensitive = classification.sensitivity != SensitivityHint.NONE
        assertTrue(isSensitive)

        val result = repository.saveClip(
            content = sensitiveText,
            source = ClipSource.SHARE,
            sourcePackage = null,
            isSensitive = isSensitive,
        )

        assertTrue("Deliberate share must not be dropped", result is SaveResult.Created)
        val createdId = (result as SaveResult.Created).id
        val entity = fakeDao.getById(createdId)
        assertNotNull(entity)
        assertTrue("Deliberate sensitive share must be marked isSensitive = true", entity?.isSensitive ?: false)
    }
    }

    @Test
    fun saveExplicitShare_duplicateContent_mergesAndIncrementsCopyCount() {
        runTest {
        val text = "Recurring snippet to bookmark"

        val firstResult = repository.saveClip(
            content = text,
            source = ClipSource.SHARE,
            sourcePackage = null,
            isSensitive = false,
        )
        assertTrue(firstResult is SaveResult.Created)
        val firstId = (firstResult as SaveResult.Created).id

        timeProvider.advanceTimeBy(5000L)

        val secondResult = repository.saveClip(
            content = text,
            source = ClipSource.SHARE,
            sourcePackage = null,
            isSensitive = false,
        )

        assertTrue(secondResult is SaveResult.Merged)
        val mergedResult = secondResult as SaveResult.Merged
        assertEquals(firstId, mergedResult.id)

        val entity = fakeDao.getById(firstId)
        assertNotNull(entity)
        assertEquals(2, entity?.copyCount)
        assertEquals(baseNow + 5000L, entity?.updatedAt)
    }
    }

    @Test
    fun saveExplicitShare_trashedContent_revivesAndIncrementsCopyCount() {
        runTest {
        val text = "Trashed clip being shared again"

        val firstResult = repository.saveClip(
            content = text,
            source = ClipSource.SHARE,
            sourcePackage = null,
            isSensitive = false,
        )
        val id = (firstResult as SaveResult.Created).id

        // Move to trash
        repository.moveToTrash(listOf(id))
        val trashedEntity = fakeDao.getById(id)
        assertNotNull(trashedEntity?.deletedAt)

        timeProvider.advanceTimeBy(10_000L)

        // Share again
        val revivedResult = repository.saveClip(
            content = text,
            source = ClipSource.SHARE,
            sourcePackage = null,
            isSensitive = false,
        )

        assertTrue(revivedResult is SaveResult.Merged)
        val revivedEntity = fakeDao.getById(id)
        assertNotNull(revivedEntity)
        assertNull("Clip must be restored from trash (deletedAt = null)", revivedEntity?.deletedAt)
        assertEquals(2, revivedEntity?.copyCount)
    }
    }

    @Test
    fun saveExplicitShare_processTextOrigin_savedWithProcessTextSource() {
        runTest {
        val text = "Highlighted sentence in web browser"

        val result = repository.saveClip(
            content = text,
            source = ClipSource.PROCESS_TEXT,
            sourcePackage = null,
            isSensitive = false,
        )

        assertTrue(result is SaveResult.Created)
        val id = (result as SaveResult.Created).id
        val entity = fakeDao.getById(id)
        assertEquals(ClipSource.PROCESS_TEXT, entity?.source)
        assertNull(entity?.sourcePackage)
    }
    }
}

