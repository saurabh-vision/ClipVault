package com.clipvault.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.entity.FolderEntity
import com.clipvault.app.features.folders.FolderScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result model for folder item count aggregations.
 */
data class FolderItemCount(
    val folderId: Long,
    val count: Int,
)

/**
 * Pair model for bulk folder sort order updates.
 */
data class FolderOrderUpdate(
    val id: Long,
    val sortOrder: Int,
)

/**
 * Data Access Object for user-defined folders and cross-table categorization counts.
 */
@Dao
@Suppress("TooManyFunctions")
interface FolderDao {

    @Query("SELECT * FROM folders WHERE scope = :scope ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun observeByScope(scope: FolderScope): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    fun getById(id: Long): Flow<FolderEntity?>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getByIdSync(id: Long): FolderEntity?

    @Query("SELECT * FROM folders WHERE scope = :scope ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    suspend fun getByScopeSync(scope: FolderScope): List<FolderEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(folder: FolderEntity): Long

    @Update
    suspend fun update(folder: FolderEntity): Int

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("DELETE FROM folders WHERE scope = :scope")
    suspend fun deleteByScope(scope: FolderScope): Int

    @Query("UPDATE folders SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int): Int

    @Transaction
    suspend fun updateOrder(orders: List<FolderOrderUpdate>): Int {
        var updated = 0
        for (order in orders) {
            updated += updateSortOrder(order.id, order.sortOrder)
        }
        return updated
    }

    @Query("SELECT COUNT(*) FROM folders WHERE scope = :scope")
    suspend fun count(scope: FolderScope): Int

    @Query("SELECT COUNT(*) FROM folders WHERE scope = :scope")
    fun countFlow(scope: FolderScope): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) > 0 FROM folders
        WHERE scope = :scope AND name = :name COLLATE NOCASE AND (:excludeId IS NULL OR id != :excludeId)
        """,
    )
    suspend fun existsByName(scope: FolderScope, name: String, excludeId: Long?): Boolean

    // --- Scope Item Counts & No-Folder Counts ---

    @Query(
        """
        SELECT folderId, COUNT(*) AS count
        FROM clips
        WHERE deletedAt IS NULL AND folderId IS NOT NULL
        GROUP BY folderId
        """,
    )
    fun observeClipFolderCounts(): Flow<List<FolderItemCount>>

    @Query("SELECT COUNT(*) FROM clips WHERE deletedAt IS NULL AND folderId IS NULL")
    fun observeClipNoFolderCount(): Flow<Int>

    @Query(
        """
        SELECT folderId, COUNT(*) AS count
        FROM templates
        WHERE folderId IS NOT NULL
        GROUP BY folderId
        """,
    )
    fun observeTemplateFolderCounts(): Flow<List<FolderItemCount>>

    @Query("SELECT COUNT(*) FROM templates WHERE folderId IS NULL")
    fun observeTemplateNoFolderCount(): Flow<Int>

    @Query(
        """
        SELECT folderId, COUNT(*) AS count
        FROM vault_entries
        WHERE deletedAt IS NULL AND folderId IS NOT NULL
        GROUP BY folderId
        """,
    )
    fun observeVaultFolderCounts(): Flow<List<FolderItemCount>>

    @Query("SELECT COUNT(*) FROM vault_entries WHERE deletedAt IS NULL AND folderId IS NULL")
    fun observeVaultNoFolderCount(): Flow<Int>

    // --- Folder Deletion Helpers ---

    @Query("SELECT COUNT(*) FROM clips WHERE folderId = :folderId AND deletedAt IS NULL")
    suspend fun countClipsInFolder(folderId: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM clips
        WHERE folderId = :folderId AND deletedAt IS NULL AND isPinned = 0 AND isFavorite = 0
        """,
    )
    suspend fun countProtectedClipsInFolder(folderId: Long): Int

    @Query("SELECT COUNT(*) FROM templates WHERE folderId = :folderId")
    suspend fun countTemplatesInFolder(folderId: Long): Int

    @Query("SELECT COUNT(*) FROM vault_entries WHERE folderId = :folderId AND deletedAt IS NULL")
    suspend fun countVaultEntriesInFolder(folderId: Long): Int

    // --- Startup / Maintenance Integrity Repair ---

    @Query(
        """
        UPDATE clips
        SET folderId = NULL
        WHERE folderId IS NOT NULL AND folderId NOT IN (SELECT id FROM folders WHERE scope = 'CLIPS')
        """,
    )
    suspend fun repairClipFolderIntegrity(): Int

    @Query(
        """
        UPDATE templates
        SET folderId = NULL
        WHERE folderId IS NOT NULL AND folderId NOT IN (SELECT id FROM folders WHERE scope = 'TEMPLATES')
        """,
    )
    suspend fun repairTemplateFolderIntegrity(): Int

    @Query(
        """
        UPDATE vault_entries
        SET folderId = NULL
        WHERE folderId IS NOT NULL AND folderId NOT IN (SELECT id FROM folders WHERE scope = 'VAULT')
        """,
    )
    suspend fun repairVaultFolderIntegrity(): Int
}

/**
 * Thread-safe delegating implementation of [FolderDao] routing calls through [DatabaseProvider].
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions")
class DelegatingFolderDao @Inject constructor(
    private val databaseProvider: DatabaseProvider,
) : FolderDao {

    private suspend fun dao(): FolderDao = databaseProvider.getDatabase().folderDao()

    override fun observeByScope(scope: FolderScope): Flow<List<FolderEntity>> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().observeByScope(scope) }
    }

    override fun getById(id: Long): Flow<FolderEntity?> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().getById(id) }
    }

    override suspend fun getByIdSync(id: Long): FolderEntity? = dao().getByIdSync(id)

    override suspend fun getByScopeSync(scope: FolderScope): List<FolderEntity> = dao().getByScopeSync(scope)

    override suspend fun insert(folder: FolderEntity): Long = dao().insert(folder)

    override suspend fun update(folder: FolderEntity): Int = dao().update(folder)

    override suspend fun delete(id: Long): Int = dao().delete(id)

    override suspend fun deleteByScope(scope: FolderScope): Int = dao().deleteByScope(scope)

    override suspend fun updateSortOrder(id: Long, sortOrder: Int): Int = dao().updateSortOrder(id, sortOrder)

    override suspend fun updateOrder(orders: List<FolderOrderUpdate>): Int = dao().updateOrder(orders)

    override suspend fun count(scope: FolderScope): Int = dao().count(scope)

    override fun countFlow(scope: FolderScope): Flow<Int> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().countFlow(scope) }
    }

    override suspend fun existsByName(scope: FolderScope, name: String, excludeId: Long?): Boolean {
        return dao().existsByName(scope, name, excludeId)
    }

    override fun observeClipFolderCounts(): Flow<List<FolderItemCount>> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().observeClipFolderCounts() }
    }

    override fun observeClipNoFolderCount(): Flow<Int> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().observeClipNoFolderCount() }
    }

    override fun observeTemplateFolderCounts(): Flow<List<FolderItemCount>> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().observeTemplateFolderCounts() }
    }

    override fun observeTemplateNoFolderCount(): Flow<Int> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().observeTemplateNoFolderCount() }
    }

    override fun observeVaultFolderCounts(): Flow<List<FolderItemCount>> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().observeVaultFolderCounts() }
    }

    override fun observeVaultNoFolderCount(): Flow<Int> {
        return databaseProvider.state
            .filterIsInstance<DatabaseState.Ready>()
            .flatMapLatest { it.database.folderDao().observeVaultNoFolderCount() }
    }

    override suspend fun countClipsInFolder(folderId: Long): Int = dao().countClipsInFolder(folderId)

    override suspend fun countProtectedClipsInFolder(folderId: Long): Int = dao().countProtectedClipsInFolder(folderId)

    override suspend fun countTemplatesInFolder(folderId: Long): Int = dao().countTemplatesInFolder(folderId)

    override suspend fun countVaultEntriesInFolder(folderId: Long): Int = dao().countVaultEntriesInFolder(folderId)

    override suspend fun repairClipFolderIntegrity(): Int = dao().repairClipFolderIntegrity()

    override suspend fun repairTemplateFolderIntegrity(): Int = dao().repairTemplateFolderIntegrity()

    override suspend fun repairVaultFolderIntegrity(): Int = dao().repairVaultFolderIntegrity()
}
