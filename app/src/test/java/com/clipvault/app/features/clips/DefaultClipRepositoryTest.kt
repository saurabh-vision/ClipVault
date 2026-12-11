package com.clipvault.app.features.clips

import app.cash.turbine.test
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeCapturePreferences
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.data.local.dao.FakeFolderDao
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.data.local.entity.FolderEntity
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.rules.ClipRule
import com.clipvault.app.features.rules.OtpExpiry
import com.clipvault.app.features.rules.RuleAction
import com.clipvault.app.features.rules.RuleApplier
import com.clipvault.app.features.rules.RuleCondition
import com.clipvault.app.features.rules.RuleContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultClipRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeDao: FakeClipDao
    private lateinit var classifier: DefaultClipClassifier
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var retentionPreferences: FakeRetentionPreferences
    private lateinit var repository: DefaultClipRepository

    @Before
    fun setUp() {
        fakeDao = FakeClipDao()
        classifier = DefaultClipClassifier()
        timeProvider = FakeTimeProvider(1_000_000L)
        retentionPreferences = FakeRetentionPreferences()
        repository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = classifier,
            timeProvider = timeProvider,
            retentionPreferences = retentionPreferences,
            ioDispatcher = testDispatcher,
        )
    }

    @Test
    fun saveClip_createsNewClip_whenContentIsNew() {
        runTest(testDispatcher) {
        val result = repository.saveClip(
            content = "Hello ClipVault",
            source = ClipSource.MANUAL,
        )

        assertTrue(result is SaveResult.Created)
        val id = (result as SaveResult.Created).id

        val saved = repository.getById(id)
        assertNotNull(saved)
        assertEquals("Hello ClipVault", saved?.content)
        assertEquals(ClipType.TEXT, saved?.type)
        assertEquals(1, saved?.copyCount)
        assertFalse(saved?.isSensitive ?: true)
        assertNull(saved?.expiresAt)
        assertNull(saved?.deletedAt)
    }
    }

    @Test
    fun saveClip_ignoresEmptyOrBlankContent() {
        runTest(testDispatcher) {
        val resultEmpty = repository.saveClip("", ClipSource.KEYBOARD)
        val resultWhitespace = repository.saveClip("   \n\t  ", ClipSource.KEYBOARD)

        assertEquals(SaveResult.Ignored, resultEmpty)
        assertEquals(SaveResult.Ignored, resultWhitespace)

        repository.observeActive().test {
            val items = awaitItem()
            assertTrue(items.isEmpty())
        }
    }
    }

    @Test
    fun saveClip_mergesDuplicate_bumpsCopyCountAndUpdatesTimestamp() {
        runTest(testDispatcher) {
        val firstSave = repository.saveClip("duplicate content", ClipSource.KEYBOARD)
        assertTrue(firstSave is SaveResult.Created)
        val originalId = (firstSave as SaveResult.Created).id

        timeProvider.advanceTimeBy(5_000L)

        val secondSave = repository.saveClip("duplicate content", ClipSource.SHARE)
        assertTrue(secondSave is SaveResult.Merged)
        assertEquals(originalId, (secondSave as SaveResult.Merged).id)

        val mergedClip = repository.getById(originalId)
        assertNotNull(mergedClip)
        assertEquals(2, mergedClip?.copyCount)
        assertEquals(1_005_000L, mergedClip?.updatedAt)
    }
    }

    @Test
    fun saveClip_revivesTrashedClipOnDuplicate() {
        runTest(testDispatcher) {
        val save = repository.saveClip("revive me", ClipSource.MANUAL)
        val id = (save as SaveResult.Created).id

        repository.moveToTrash(listOf(id))
        assertTrue(repository.getById(id)?.isTrashed == true)

        timeProvider.advanceTimeBy(2_000L)
        val reSave = repository.saveClip("revive me", ClipSource.MANUAL)
        assertTrue(reSave is SaveResult.Merged)

        val revived = repository.getById(id)
        assertNotNull(revived)
        assertFalse(revived?.isTrashed ?: true)
        assertEquals(2, revived?.copyCount)
    }
    }

    @Test
    fun saveClip_classifiesUrlAndOtpCorrectly() {
        runTest(testDispatcher) {
        val urlResult = repository.saveClip("https://clipvault.org/about", ClipSource.SHARE)
        val urlId = (urlResult as SaveResult.Created).id
        val urlClip = repository.getById(urlId)
        assertEquals(ClipType.URL, urlClip?.type)

        val otpResult = repository.saveClip(
            "Your login OTP code is 492015 valid for 10 mins",
            ClipSource.KEYBOARD,
        )
        val otpId = (otpResult as SaveResult.Created).id
        val otpClip = repository.getById(otpId)
        assertEquals(ClipType.OTP, otpClip?.type)
        assertNotNull(otpClip?.expiresAt)
        // 10 minutes = 600_000 millis
        assertEquals(1_000_000L + 600_000L, otpClip?.expiresAt)
    }
    }

    @Test
    fun saveClip_flagsSensitiveData() {
        runTest(testDispatcher) {
        // Visa valid test number with Luhn passing: 4111 1111 1111 1111
        val cardResult = repository.saveClip("4111 1111 1111 1111", ClipSource.MANUAL)
        val cardId = (cardResult as SaveResult.Created).id
        val cardClip = repository.getById(cardId)
        assertTrue(cardClip?.isSensitive == true)
    }
    }

    @Test
    fun saveClip_truncatesContentExceedingMaxLength() {
        runTest(testDispatcher) {
        val longText = "A".repeat(120_000)
        val result = repository.saveClip(longText, ClipSource.MANUAL)

        assertTrue(result is SaveResult.Created)
        val saved = repository.getById((result as SaveResult.Created).id)
        assertNotNull(saved)
        assertEquals(ClipRepository.MAX_CONTENT_LENGTH, saved?.content?.length)
    }
    }

    @Test
    fun pinAndFavorite_togglesCorrectly() {
        runTest(testDispatcher) {
        val result = repository.saveClip("Toggle test", ClipSource.MANUAL)
        val id = (result as SaveResult.Created).id

        repository.setPinned(id, true)
        assertTrue(repository.getById(id)?.isPinned == true)

        repository.setFavorite(id, true)
        assertTrue(repository.getById(id)?.isFavorite == true)

        repository.setPinned(id, false)
        assertFalse(repository.getById(id)?.isPinned ?: true)
    }
    }

    @Test
    fun runMaintenance_deletesExpiredAndRetentionExceededTrash() {
        runTest(testDispatcher) {
        // 1. Trashed clip older than 30 days
        val oldTrashSave = repository.saveClip("Old trashed clip", ClipSource.MANUAL)
        val oldTrashId = (oldTrashSave as SaveResult.Created).id
        timeProvider.setTime(10_000_000L)
        repository.moveToTrash(listOf(oldTrashId))

        // 2. Trashed clip recently deleted (1 day ago)
        timeProvider.setTime(40_000_000L)
        val recentTrashSave = repository.saveClip("Recent trashed clip", ClipSource.MANUAL)
        val recentTrashId = (recentTrashSave as SaveResult.Created).id
        repository.moveToTrash(listOf(recentTrashId))

        // 3. Expired OTP clip (expires at 40_600_000L)
        val otpSave = repository.saveClip("Your OTP is 738192", ClipSource.KEYBOARD)
        val otpId = (otpSave as SaveResult.Created).id

        // 4. Regular active clip
        val activeSave = repository.saveClip("Active normal clip", ClipSource.MANUAL)
        val activeId = (activeSave as SaveResult.Created).id

        // Advance time to 42_000_000L + 30 days
        // 30 days in ms = 30 * 86_400_000 = 2_592_000_000L
        timeProvider.setTime(10_000_000L + 2_600_000_000L)

        val maintenanceResult = repository.runMaintenance(
            RetentionSettings(trashRetention = TrashRetention.DAYS_30),
        )

        assertEquals(1, maintenanceResult.trashedDeleted)
        assertEquals(1, maintenanceResult.expiredDeleted)

        assertNull(repository.getById(oldTrashId))
        assertNull(repository.getById(otpId))
        assertNotNull(repository.getById(recentTrashId))
        assertNotNull(repository.getById(activeId))
    }
    }

    @Test
    fun search_ftsMatch_returnsActiveMatchingClips() {
        runTest(testDispatcher) {
        repository.saveClip("Android Kotlin developer guide", ClipSource.MANUAL)
        repository.saveClip("Swift iOS developer guide", ClipSource.MANUAL)

        repository.search("Android").test {
            val results = awaitItem()
            assertEquals(1, results.size)
            assertTrue(results.first().content.contains("Android"))
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun search_sensitiveClips_neverReturnedInSearch() {
        runTest(testDispatcher) {
        // 4111 1111 1111 1111 is classified as sensitive credit card
        val saveResult = repository.saveClip("4111 1111 1111 1111", ClipSource.MANUAL)
        val clipId = (saveResult as SaveResult.Created).id
        assertTrue(repository.getById(clipId)?.isSensitive == true)

        repository.search("4111").test {
            val results = awaitItem()
            assertTrue(results.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun search_likeFallback_returnsSubstrings() {
        runTest(testDispatcher) {
        repository.saveClip("unbelievable", ClipSource.MANUAL)

        // "liev" is a substring (not a word prefix)
        repository.search("liev").test {
            val results = awaitItem()
            assertEquals(1, results.size)
            assertEquals("unbelievable", results.first().content)
            cancelAndIgnoreRemainingEvents()
        }
    }
    }

    @Test
    fun setExpiry_updatesPinnedFavoriteAndClearsWhenNull() {
        runTest(testDispatcher) {
        val id = (repository.saveClip("Keep me", ClipSource.MANUAL) as SaveResult.Created).id
        repository.setPinned(id, true)
        repository.setFavorite(id, true)

        repository.setExpiry(listOf(id), 3_600_000L)
        assertEquals(timeProvider.nowMillis() + 3_600_000L, repository.getById(id)?.expiresAt)

        repository.setExpiry(listOf(id), null)
        assertNull(repository.getById(id)?.expiresAt)
    }
    }

    @Test
    fun saveClip_withRulesAndFolders_mergesCorrectlyWithoutOverwritingPinnedOrExistingFolder() {
        runTest(testDispatcher) {
            val applierScope = CoroutineScope(SupervisorJob() + testDispatcher)
            try {
                val fakeFolderDao = FakeFolderDao()
                val fakeCapturePrefs = FakeCapturePreferences()
                val clipsFolderId = fakeFolderDao.insert(
                    FolderEntity(
                        scope = FolderScope.CLIPS,
                        name = "Work",
                        iconKey = "work",
                        colorHex = "#1E88E5",
                        sortOrder = 0,
                        createdAt = 1L,
                        updatedAt = 1L,
                    ),
                )
                val vaultFolderId = fakeFolderDao.insert(
                    FolderEntity(
                        scope = FolderScope.VAULT,
                        name = "Secrets",
                        iconKey = "key",
                        colorHex = "#1E88E5",
                        sortOrder = 0,
                        createdAt = 1L,
                        updatedAt = 1L,
                    ),
                )
                val ruleApplier = RuleApplier(
                    capturePreferences = fakeCapturePrefs,
                    appScope = applierScope,
                    ioDispatcher = testDispatcher,
                )
                val repo = DefaultClipRepository(
                    clipDao = fakeDao,
                    classifier = classifier,
                    timeProvider = timeProvider,
                    retentionPreferences = retentionPreferences,
                    ioDispatcher = testDispatcher,
                    ruleApplier = ruleApplier,
                    folderDao = fakeFolderDao,
                )
                fakeCapturePrefs.setOtpExpiry(OtpExpiry.MIN_5)
                fakeCapturePrefs.setRules(
                    listOf(
                        ClipRule(
                            id = "mark-url",
                            name = "Work links",
                            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.URL))),
                            actions = listOf(
                                RuleAction.MarkSensitive,
                                RuleAction.MoveToFolder(clipsFolderId),
                                RuleAction.ExpireAfter(120_000L),
                            ),
                        ),
                    ),
                )
                testScheduler.advanceUntilIdle()

                // Vault folder ID must be ignored even if passed explicitly
                val ignoredFolderSave = repo.saveClip(
                    content = "plain text",
                    source = ClipSource.MANUAL,
                    options = SaveOptions(folderId = vaultFolderId, skipRules = true),
                ) as SaveResult.Created
                assertNull(repo.getById(ignoredFolderSave.id)?.folderId)

                // Initial non-rule save gets merged with rule save later: upgrades sensitive & assigns folderId
                val baseId = (
                    repo.saveClip(
                        content = "https://portal.example.com",
                        source = ClipSource.MANUAL,
                        options = SaveOptions(skipRules = true),
                    ) as SaveResult.Created
                    ).id
                assertFalse(repo.getById(baseId)?.isSensitive ?: true)
                assertNull(repo.getById(baseId)?.folderId)

                timeProvider.advanceTimeBy(5_000L)
                val mergeResult = repo.saveClip(
                    content = "https://portal.example.com",
                    source = ClipSource.SHARE,
                    options = SaveOptions(ruleContext = RuleContext(ClipSource.SHARE)),
                )
                assertTrue(mergeResult is SaveResult.Merged)
                val merged = repo.getById(baseId)
                assertTrue(merged?.isSensitive == true)
                assertEquals(clipsFolderId, merged?.folderId)
                assertEquals(timeProvider.nowMillis() + 120_000L, merged?.expiresAt)

                // Pinned clip preserves existing expiresAt (even null) on duplicate merge
                repo.setPinned(baseId, true)
                repo.setExpiry(listOf(baseId), null)
                timeProvider.advanceTimeBy(5_000L)
                repo.saveClip("https://portal.example.com", ClipSource.KEYBOARD)
                assertNull(repo.getById(baseId)?.expiresAt)
            } finally {
                applierScope.cancel()
            }
        }
    }

    @Test
    fun saveClip_concurrentSameContent_insertsExactlyOneRow() = runTest(testDispatcher) {
        val concurrentRepo = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = classifier,
            timeProvider = timeProvider,
            retentionPreferences = retentionPreferences,
            ioDispatcher = Dispatchers.Default,
        )

        val results = (1..20).map { idx ->
            async(Dispatchers.Default) {
                val src = when (idx % 3) {
                    0 -> ClipSource.KEYBOARD
                    1 -> ClipSource.MANUAL
                    else -> ClipSource.SHARE
                }
                concurrentRepo.saveClip("concurrent identical clip", src)
            }
        }.awaitAll()

        assertEquals(1, fakeDao.allClips.size)
        assertEquals(1, results.count { it is SaveResult.Created })
        assertEquals(19, results.count { it is SaveResult.Merged })
    }
}

