package com.clipvault.app.features.quickaccess

import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.clipvault.app.core.util.FakeClipboardHelper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.AppDatabase
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.FakeClipDao
import com.clipvault.app.data.local.FakeDatabaseProvider
import com.clipvault.app.data.local.FakeRetentionPreferences
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.DefaultClipClassifier
import com.clipvault.app.features.clips.DefaultClipRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QuickPanelViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeDao: FakeClipDao
    private lateinit var clipRepository: DefaultClipRepository
    private lateinit var databaseProvider: FakeDatabaseProvider
    private lateinit var clipboardHelper: FakeClipboardHelper

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeDao = FakeClipDao()
        clipRepository = DefaultClipRepository(
            clipDao = fakeDao,
            classifier = DefaultClipClassifier(),
            timeProvider = FakeTimeProvider(1_000_000L),
            retentionPreferences = FakeRetentionPreferences(),
            ioDispatcher = testDispatcher,
        )
        databaseProvider = FakeDatabaseProvider(DatabaseState.Opening)
        clipboardHelper = FakeClipboardHelper()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun databaseNotReady_initialStateReflectsNotReady() {
        runTest(testDispatcher) {
        val viewModel = QuickPanelViewModel(
            clipRepository = clipRepository,
            databaseProvider = databaseProvider,
            clipboardHelper = clipboardHelper,
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDatabaseReady)
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.clips.isEmpty())
    }
    }

    @Test
    fun databaseReady_emitsRankedClips() {
        runTest(testDispatcher) {
        fakeDao.insert(
            ClipEntity(
                id = 1,
                content = "Regular clip",
                contentHash = "hash1",
                type = ClipType.TEXT,
                isPinned = false,
                isSensitive = false,
                createdAt = 1000L,
                updatedAt = 1000L,
                source = ClipSource.KEYBOARD,
            ),
        )
        fakeDao.insert(
            ClipEntity(
                id = 2,
                content = "Sensitive password",
                contentHash = "hash2",
                type = ClipType.TEXT,
                isPinned = false,
                isSensitive = true,
                createdAt = 1050L,
                updatedAt = 1050L,
                source = ClipSource.KEYBOARD,
            ),
        )

        val readyDb = createDummyDatabase()
        databaseProvider.mutableState.value = DatabaseState.Ready(readyDb)

        val viewModel = QuickPanelViewModel(
            clipRepository = clipRepository,
            databaseProvider = databaseProvider,
            clipboardHelper = clipboardHelper,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isDatabaseReady)
        assertEquals(1, viewModel.uiState.value.clips.size)
        assertEquals("Regular clip", viewModel.uiState.value.clips[0].content)

        // Copy clip
        viewModel.copyClip(viewModel.uiState.value.clips[0])
        assertEquals("Regular clip", clipboardHelper.lastCopiedText)
    }
    }

    private fun createDummyDatabase(): AppDatabase {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe")
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocateMethod = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return allocateMethod.invoke(unsafe, DummyAppDatabase::class.java) as AppDatabase
    }

    private class DummyAppDatabase : AppDatabase() {
        override fun clipDao(): com.clipvault.app.data.local.dao.ClipDao = throw UnsupportedOperationException()
        override fun vaultDao(): com.clipvault.app.data.local.dao.VaultDao = throw UnsupportedOperationException()
        override fun templateDao(): com.clipvault.app.data.local.dao.TemplateDao = throw UnsupportedOperationException()
        override fun folderDao(): com.clipvault.app.data.local.dao.FolderDao = throw UnsupportedOperationException()
        override fun clearAllTables() {
            // No-op for test dummy
        }
        override fun createInvalidationTracker(): androidx.room.InvalidationTracker =
            throw UnsupportedOperationException()
        override fun createOpenHelper(config: androidx.room.DatabaseConfiguration): SupportSQLiteOpenHelper =
            throw UnsupportedOperationException()
    }
}
