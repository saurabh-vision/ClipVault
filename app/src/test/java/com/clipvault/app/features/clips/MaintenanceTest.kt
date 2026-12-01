package com.clipvault.app.features.clips

import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MaintenanceTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeDao: FakeClipDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var retentionPreferences: FakeRetentionPreferences
    private lateinit var repository: DefaultClipRepository

    private val dayMillis = 86_400_000L
    private val baseNow = 1_000_000_000L

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        timeProvider = FakeTimeProvider(baseNow)
        retentionPreferences = FakeRetentionPreferences()
        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = timeProvider,
            retentionPreferences = retentionPreferences,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun runMaintenance_deletesExpiredActiveClips_whenAutoDeleteEnabled() {
        runTest(testDispatcher) {
        val expiredId = fakeDao.insert(
            createClip(
                content = "123456",
                type = ClipType.OTP,
                expiresAt = baseNow - 10_000L,
            ),
        )
        val validId = fakeDao.insert(
            createClip(
                content = "654321",
                type = ClipType.OTP,
                expiresAt = baseNow + 10_000L,
            ),
        )

        val result = repository.runMaintenance(
            RetentionSettings(autoDeleteExpired = true),
        )

        assertEquals(1, result.expiredDeleted)
        assertNull(repository.getById(expiredId))
        assertNotNull(repository.getById(validId))
    }
    }

    @Test
    fun runMaintenance_doesNotDeleteExpiredClips_whenAutoDeleteDisabled() {
        runTest(testDispatcher) {
        val expiredId = fakeDao.insert(
            createClip(
                content = "123456",
                type = ClipType.OTP,
                expiresAt = baseNow - 10_000L,
            ),
        )

        val result = repository.runMaintenance(
            RetentionSettings(autoDeleteExpired = false),
        )

        assertEquals(0, result.expiredDeleted)
        assertNotNull(repository.getById(expiredId))
    }
    }

    @Test
    fun runMaintenance_trashRetention_purgesOlderThanCutoff_andRespectsNever() {
        runTest(testDispatcher) {
        val oldTrashId = fakeDao.insert(
            createClip(
                content = "Old trash",
                deletedAt = baseNow - (10 * dayMillis), // 10 days old
            ),
        )
        val freshTrashId = fakeDao.insert(
            createClip(
                content = "Fresh trash",
                deletedAt = baseNow - (2 * dayMillis), // 2 days old
            ),
        )

        // 1. With NEVER retention: neither is deleted
        val resultNever = repository.runMaintenance(
            RetentionSettings(trashRetention = TrashRetention.NEVER),
        )
        assertEquals(0, resultNever.trashDeleted)
        assertNotNull(repository.getById(oldTrashId))
        assertNotNull(repository.getById(freshTrashId))

        // 2. With 7 days retention: old trash is deleted, fresh trash is kept
        val result7Days = repository.runMaintenance(
            RetentionSettings(trashRetention = TrashRetention.DAYS_7),
        )
        assertEquals(1, result7Days.trashDeleted)
        assertNull(repository.getById(oldTrashId))
        assertNotNull(repository.getById(freshTrashId))
    }
    }

    @Test
    fun runMaintenance_historyRetention_movesOldActiveToTrash_skippingPinnedFavoriteFoldered() {
        runTest(testDispatcher) {
            val oldTime = baseNow - (35 * dayMillis)

            val normalOldId = fakeDao.insert(
                createClip(content = "Normal Old", updatedAt = oldTime),
            )
            val pinnedOldId = fakeDao.insert(
                createClip(content = "Pinned Old", updatedAt = oldTime, isPinned = true),
            )
            val favoriteOldId = fakeDao.insert(
                createClip(content = "Favorite Old", updatedAt = oldTime, isFavorite = true),
            )
            val folderedOldId = fakeDao.insert(
                createClip(content = "Foldered Old", updatedAt = oldTime, folderId = 99L),
            )
            val recentId = fakeDao.insert(
                createClip(content = "Recent", updatedAt = baseNow - (5 * dayMillis)),
            )

            val result = repository.runMaintenance(
                RetentionSettings(historyRetention = HistoryRetention.DAYS_30),
            )

            assertEquals(1, result.historyTrashed)

            // Normal old clip was moved to trash (deletedAt is set to baseNow)
            val normalOld = repository.getById(normalOldId)
            assertNotNull(normalOld)
            assertEquals(baseNow, normalOld?.deletedAt)

            // Protected clips are untouched (deletedAt remains null)
            assertNull(repository.getById(pinnedOldId)?.deletedAt)
            assertNull(repository.getById(favoriteOldId)?.deletedAt)
            assertNull(repository.getById(folderedOldId)?.deletedAt)
            assertNull(repository.getById(recentId)?.deletedAt)
        }
    }

    @Test
    fun runMaintenance_isIdempotent() {
        runTest(testDispatcher) {
        fakeDao.insert(
            createClip(
                content = "Old trash",
                deletedAt = baseNow - (15 * dayMillis),
            ),
        )

        val first = repository.runMaintenance(RetentionSettings(trashRetention = TrashRetention.DAYS_7))
        assertEquals(1, first.trashDeleted)

        val second = repository.runMaintenance(RetentionSettings(trashRetention = TrashRetention.DAYS_7))
        assertEquals(0, second.trashDeleted)
        assertEquals(0, second.expiredDeleted)
        assertEquals(0, second.historyTrashed)
    }
    }

    @Test
    fun runMaintenance_boundaryTimes_handlesCutoffCorrectly() {
        runTest(testDispatcher) {
        val cutoff = baseNow - (30 * dayMillis)

        // Item 1: Exactly at cutoff -> moved to trash
        val atCutoffId = fakeDao.insert(
            createClip(content = "At Cutoff", updatedAt = cutoff),
        )
        // Item 2: 1ms before cutoff (older) -> moved to trash
        val beforeCutoffId = fakeDao.insert(
            createClip(content = "Before Cutoff", updatedAt = cutoff - 1L),
        )
        // Item 3: 1ms after cutoff (newer) -> NOT moved to trash
        val afterCutoffId = fakeDao.insert(
            createClip(content = "After Cutoff", updatedAt = cutoff + 1L),
        )

        val countPreview = repository.countOldActiveForHistoryRetention(cutoff)
        assertEquals(2, countPreview)

        val result = repository.runMaintenance(
            RetentionSettings(historyRetention = HistoryRetention.DAYS_30),
        )
        assertEquals(2, result.historyTrashed)

        assertNotNull(repository.getById(atCutoffId)?.deletedAt)
        assertNotNull(repository.getById(beforeCutoffId)?.deletedAt)
        assertNull(repository.getById(afterCutoffId)?.deletedAt)
    }
    }

    @Test
    fun runMaintenance_concurrentCalls_serializedSafelyByMutex() {
        runTest(testDispatcher) {
        repeat(5) { i ->
            fakeDao.insert(
                createClip(
                    content = "Expired $i",
                    expiresAt = baseNow - 1000L,
                ),
            )
        }

        // Launch 3 concurrent maintenance calls
        val deferreds = listOf(
            async(Dispatchers.Default) { repository.runMaintenance(RetentionSettings()) },
            async(Dispatchers.Default) { repository.runMaintenance(RetentionSettings()) },
            async(Dispatchers.Default) { repository.runMaintenance(RetentionSettings()) },
        )

        val results = deferreds.awaitAll()
        val totalExpiredDeleted = results.sumOf { it.expiredDeleted }
        assertEquals(5, totalExpiredDeleted)
    }
    }

    @Suppress("LongParameterList")
    private fun createClip(
        content: String,
        type: ClipType = ClipType.TEXT,
        updatedAt: Long = baseNow,
        expiresAt: Long? = null,
        deletedAt: Long? = null,
        isPinned: Boolean = false,
        isFavorite: Boolean = false,
        folderId: Long? = null,
    ): ClipEntity = ClipEntity(
        id = 0,
        content = content,
        contentHash = content.hashCode().toString(),
        type = type,
        source = ClipSource.MANUAL,
        isPinned = isPinned,
        isFavorite = isFavorite,
        folderId = folderId,
        createdAt = updatedAt,
        updatedAt = updatedAt,
        expiresAt = expiresAt,
        deletedAt = deletedAt,
    )
}

