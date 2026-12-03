package com.clipvault.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result model representing the count of active and soft-deleted items.
 */
data class ClipCounts(
    val activeCount: Int,
    val trashCount: Int,
)

/**
 * Data Access Object for clipboard history records.
 *
 * All observable read methods return [Flow] for reactive UI updates.
 * Write and one-shot read methods are main-safe suspending functions.
 */
@Dao
@Suppress("TooManyFunctions")
interface ClipDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(clip: ClipEntity): Long

    @Update
    suspend fun update(clip: ClipEntity): Int

    @Query("SELECT * FROM clips WHERE id = :id")
    suspend fun getById(id: Long): ClipEntity?

    @Query("SELECT * FROM clips WHERE contentHash = :hash AND deletedAt IS NULL LIMIT 1")
    suspend fun findActiveByHash(hash: String): ClipEntity?

    @Query("SELECT * FROM clips WHERE contentHash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): ClipEntity?

    @Query("SELECT * FROM clips WHERE deletedAt IS NULL ORDER BY isPinned DESC, updatedAt DESC")
    fun observeActive(): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE isFavorite = 1 AND deletedAt IS NULL ORDER BY isPinned DESC, updatedAt DESC")
    fun observeFavorites(): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE isPinned = 1 AND deletedAt IS NULL ORDER BY updatedAt DESC")
    fun observePinned(): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE type = :type AND deletedAt IS NULL ORDER BY isPinned DESC, updatedAt DESC")
    fun observeByType(type: ClipType): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT * FROM clips WHERE deletedAt IS NULL AND folderId = :folderId
        ORDER BY isPinned DESC, updatedAt DESC
        """
    )
    fun observeByFolder(folderId: Long): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT * FROM clips WHERE deletedAt IS NULL AND folderId IS NULL
        ORDER BY isPinned DESC, updatedAt DESC
        """
    )
    fun observeNoFolder(): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM clips WHERE deletedAt IS NULL) AS activeCount,
            (SELECT COUNT(*) FROM clips WHERE deletedAt IS NOT NULL) AS trashCount
        """,
    )
    fun observeCounts(): Flow<ClipCounts>

    @Query(
        """
        SELECT c.* FROM clips c
        JOIN clips_fts fts ON fts.docid = c.rowid
        WHERE clips_fts MATCH :matchQuery
          AND c.deletedAt IS NULL
          AND (:type IS NULL OR c.type = :type)
          AND (:favoriteOnly = 0 OR c.isFavorite = 1)
          AND (:minTimestamp IS NULL OR c.updatedAt >= :minTimestamp)
        ORDER BY c.isPinned DESC, c.updatedAt DESC
        """,
    )
    fun searchActive(
        matchQuery: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT c.* FROM clips c
        JOIN clips_fts fts ON fts.docid = c.rowid
        WHERE clips_fts MATCH :matchQuery
          AND c.deletedAt IS NOT NULL
          AND (:type IS NULL OR c.type = :type)
          AND (:minTimestamp IS NULL OR c.deletedAt >= :minTimestamp)
        ORDER BY c.deletedAt DESC
        """,
    )
    fun searchTrash(
        matchQuery: String,
        type: ClipType?,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT * FROM clips
        WHERE content LIKE :likePattern
          AND deletedAt IS NULL
          AND (:type IS NULL OR type = :type)
          AND (:favoriteOnly = 0 OR isFavorite = 1)
          AND (:minTimestamp IS NULL OR updatedAt >= :minTimestamp)
        ORDER BY isPinned DESC, updatedAt DESC
        """,
    )
    fun searchLikeActive(
        likePattern: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT * FROM clips
        WHERE content LIKE :likePattern
          AND deletedAt IS NOT NULL
          AND (:type IS NULL OR type = :type)
          AND (:minTimestamp IS NULL OR deletedAt >= :minTimestamp)
        ORDER BY deletedAt DESC
        """,
    )
    fun searchLikeTrash(
        likePattern: String,
        type: ClipType?,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT c.* FROM clips c
        JOIN clips_fts fts ON fts.docid = c.rowid
        WHERE clips_fts MATCH :matchQuery
          AND c.deletedAt IS NULL
          AND (:type IS NULL OR c.type = :type)
          AND (:favoriteOnly = 0 OR c.isFavorite = 1)
          AND (:minTimestamp IS NULL OR c.updatedAt >= :minTimestamp)
          AND (:filterFolder = 0 OR (:folderId IS NULL AND c.folderId IS NULL) OR c.folderId = :folderId)
        ORDER BY c.isPinned DESC, c.updatedAt DESC
        """,
    )
    fun searchActiveWithFolder(
        matchQuery: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<ClipEntity>>

    @Query(
        """
        SELECT * FROM clips
        WHERE content LIKE :likePattern
          AND deletedAt IS NULL
          AND (:type IS NULL OR type = :type)
          AND (:favoriteOnly = 0 OR isFavorite = 1)
          AND (:minTimestamp IS NULL OR updatedAt >= :minTimestamp)
          AND (:filterFolder = 0 OR (:folderId IS NULL AND folderId IS NULL) OR folderId = :folderId)
        ORDER BY isPinned DESC, updatedAt DESC
        """,
    )
    fun searchLikeActiveWithFolder(
        likePattern: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<ClipEntity>>

    @Query("UPDATE clips SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolder(folderId: Long): Int

    @Query("UPDATE clips SET folderId = :folderId WHERE id IN (:ids)")
    suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int

    @Query("UPDATE clips SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean): Int

    @Query("UPDATE clips SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean): Int

    @Query(
        "UPDATE clips SET content = :content, contentHash = :contentHash, type = :type, updatedAt = :updatedAt WHERE id = :id",
    )
    suspend fun updateContent(
        id: Long,
        content: String,
        contentHash: String,
        type: ClipType,
        updatedAt: Long,
    ): Int

    @Query("UPDATE clips SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun moveToTrash(id: Long, deletedAt: Long): Int

    @Query("UPDATE clips SET deletedAt = :deletedAt WHERE id IN (:ids)")
    suspend fun moveToTrash(ids: List<Long>, deletedAt: Long): Int

    @Query("UPDATE clips SET deletedAt = NULL WHERE id = :id")
    suspend fun restore(id: Long): Int

    @Query("UPDATE clips SET deletedAt = NULL WHERE id IN (:ids)")
    suspend fun restore(ids: List<Long>): Int

    @Query("DELETE FROM clips WHERE id = :id")
    suspend fun deletePermanently(id: Long): Int

    @Query("DELETE FROM clips WHERE id IN (:ids)")
    suspend fun deletePermanently(ids: List<Long>): Int

    @Query("DELETE FROM clips WHERE deletedAt IS NOT NULL")
    suspend fun emptyTrash(): Int

    @Query("DELETE FROM clips WHERE deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun deleteTrashedBefore(cutoff: Long): Int

    @Query(
        "UPDATE clips SET deletedAt = :now WHERE deletedAt IS NULL AND isPinned = 0 " +
            "AND isFavorite = 0 AND folderId IS NULL AND updatedAt < :cutoff",
    )
    suspend fun moveOldActiveToTrash(cutoff: Long, now: Long): Int

    @Query(
        "SELECT COUNT(*) FROM clips WHERE deletedAt IS NULL AND isPinned = 0 " +
            "AND isFavorite = 0 AND folderId IS NULL AND updatedAt < :cutoff",
    )
    suspend fun countOldActiveForHistoryRetention(cutoff: Long): Int

    @Query("DELETE FROM clips WHERE expiresAt IS NOT NULL AND expiresAt <= :now")
    suspend fun deleteExpired(now: Long): Int

    @Query("UPDATE clips SET expiresAt = :expiresAt WHERE id IN (:ids)")
    suspend fun setExpiresAt(ids: List<Long>, expiresAt: Long?): Int

    @Query("UPDATE clips SET lastUsedAt = :usedAt WHERE id = :id")
    suspend fun markUsed(id: Long, usedAt: Long): Int

    @Query(
        """
        UPDATE clips
        SET copyCount = copyCount + 1,
            updatedAt = :now,
            lastUsedAt = :now,
            deletedAt = NULL
        WHERE id = :id
        """,
    )
    suspend fun bumpDuplicate(id: Long, now: Long): Int

    @Query(
        """
        UPDATE clips
        SET copyCount = copyCount + 1,
            updatedAt = :now,
            lastUsedAt = :now,
            deletedAt = NULL,
            isSensitive = CASE
                WHEN :forceSensitive = 1 THEN 1
                ELSE isSensitive
            END,
            folderId = CASE
                WHEN folderId IS NULL AND :targetFolderId IS NOT NULL THEN :targetFolderId
                ELSE folderId
            END,
            expiresAt = CASE
                WHEN isPinned = 0 AND isFavorite = 0 AND :expiresAt IS NOT NULL THEN :expiresAt
                ELSE expiresAt
            END
        WHERE id = :id
        """,
    )
    suspend fun bumpDuplicateWithOptions(
        id: Long,
        now: Long,
        forceSensitive: Boolean,
        targetFolderId: Long?,
        expiresAt: Long?,
    ): Int

    @Transaction
    suspend fun upsertByHash(newClip: ClipEntity): Long {
        val existing = findByHash(newClip.contentHash)
        return if (existing != null) {
            bumpDuplicate(existing.id, newClip.updatedAt)
            existing.id
        } else {
            insert(newClip)
        }
    }

    @Query("DELETE FROM clips")
    suspend fun deleteAll(): Int

    @Query("SELECT * FROM clips ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getAll(): List<ClipEntity>
}

/**
 * Thread-safe delegating [ClipDao] that routes queries to the underlying Room DAO
 * only after the encrypted database provider reaches [DatabaseState.Ready].
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions")
class DelegatingClipDao @Inject constructor(
    private val databaseProvider: DatabaseProvider,
) : ClipDao {

    override suspend fun insert(clip: ClipEntity): Long =
        databaseProvider.getDatabase().clipDao().insert(clip)

    override suspend fun update(clip: ClipEntity): Int =
        databaseProvider.getDatabase().clipDao().update(clip)

    override suspend fun getById(id: Long): ClipEntity? =
        databaseProvider.getDatabase().clipDao().getById(id)

    override suspend fun findActiveByHash(hash: String): ClipEntity? =
        databaseProvider.getDatabase().clipDao().findActiveByHash(hash)

    override suspend fun findByHash(hash: String): ClipEntity? =
        databaseProvider.getDatabase().clipDao().findByHash(hash)

    override fun observeActive(): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observeActive()
        }

    override fun observeTrash(): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observeTrash()
        }

    override fun observeFavorites(): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observeFavorites()
        }

    override fun observePinned(): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observePinned()
        }

    override fun observeByType(type: ClipType): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observeByType(type)
        }

    override fun observeByFolder(folderId: Long): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observeByFolder(folderId)
        }

    override fun observeNoFolder(): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observeNoFolder()
        }

    override fun observeCounts(): Flow<ClipCounts> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().observeCounts()
        }

    override fun searchActive(
        matchQuery: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().searchActive(matchQuery, type, favoriteOnly, minTimestamp)
        }

    override fun searchTrash(
        matchQuery: String,
        type: ClipType?,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().searchTrash(matchQuery, type, minTimestamp)
        }

    override fun searchLikeActive(
        likePattern: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().searchLikeActive(likePattern, type, favoriteOnly, minTimestamp)
        }

    override fun searchLikeTrash(
        likePattern: String,
        type: ClipType?,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().searchLikeTrash(likePattern, type, minTimestamp)
        }

    override fun searchActiveWithFolder(
        matchQuery: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().searchActiveWithFolder(
                matchQuery,
                type,
                favoriteOnly,
                minTimestamp,
                filterFolder,
                folderId,
            )
        }

    override fun searchLikeActiveWithFolder(
        likePattern: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<ClipEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.clipDao().searchLikeActiveWithFolder(
                likePattern,
                type,
                favoriteOnly,
                minTimestamp,
                filterFolder,
                folderId,
            )
        }

    override suspend fun clearFolder(folderId: Long): Int =
        databaseProvider.getDatabase().clipDao().clearFolder(folderId)

    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int =
        databaseProvider.getDatabase().clipDao().moveToFolder(ids, folderId)

    override suspend fun setPinned(id: Long, pinned: Boolean): Int =
        databaseProvider.getDatabase().clipDao().setPinned(id, pinned)

    override suspend fun setFavorite(id: Long, favorite: Boolean): Int =
        databaseProvider.getDatabase().clipDao().setFavorite(id, favorite)

    override suspend fun updateContent(
        id: Long,
        content: String,
        contentHash: String,
        type: ClipType,
        updatedAt: Long,
    ): Int =
        databaseProvider.getDatabase().clipDao().updateContent(
            id = id,
            content = content,
            contentHash = contentHash,
            type = type,
            updatedAt = updatedAt,
        )

    override suspend fun moveToTrash(id: Long, deletedAt: Long): Int =
        databaseProvider.getDatabase().clipDao().moveToTrash(id, deletedAt)

    override suspend fun moveToTrash(ids: List<Long>, deletedAt: Long): Int =
        databaseProvider.getDatabase().clipDao().moveToTrash(ids, deletedAt)

    override suspend fun restore(id: Long): Int =
        databaseProvider.getDatabase().clipDao().restore(id)

    override suspend fun restore(ids: List<Long>): Int =
        databaseProvider.getDatabase().clipDao().restore(ids)

    override suspend fun deletePermanently(id: Long): Int =
        databaseProvider.getDatabase().clipDao().deletePermanently(id)

    override suspend fun deletePermanently(ids: List<Long>): Int =
        databaseProvider.getDatabase().clipDao().deletePermanently(ids)

    override suspend fun emptyTrash(): Int =
        databaseProvider.getDatabase().clipDao().emptyTrash()

    override suspend fun deleteTrashedBefore(cutoff: Long): Int =
        databaseProvider.getDatabase().clipDao().deleteTrashedBefore(cutoff)

    override suspend fun moveOldActiveToTrash(cutoff: Long, now: Long): Int =
        databaseProvider.getDatabase().clipDao().moveOldActiveToTrash(cutoff, now)

    override suspend fun countOldActiveForHistoryRetention(cutoff: Long): Int =
        databaseProvider.getDatabase().clipDao().countOldActiveForHistoryRetention(cutoff)

    override suspend fun deleteExpired(now: Long): Int =
        databaseProvider.getDatabase().clipDao().deleteExpired(now)

    override suspend fun setExpiresAt(ids: List<Long>, expiresAt: Long?): Int =
        databaseProvider.getDatabase().clipDao().setExpiresAt(ids, expiresAt)

    override suspend fun markUsed(id: Long, usedAt: Long): Int =
        databaseProvider.getDatabase().clipDao().markUsed(id, usedAt)

    override suspend fun bumpDuplicate(id: Long, now: Long): Int =
        databaseProvider.getDatabase().clipDao().bumpDuplicate(id, now)

    override suspend fun bumpDuplicateWithOptions(
        id: Long,
        now: Long,
        forceSensitive: Boolean,
        targetFolderId: Long?,
        expiresAt: Long?,
    ): Int =
        databaseProvider.getDatabase().clipDao().bumpDuplicateWithOptions(
            id = id,
            now = now,
            forceSensitive = forceSensitive,
            targetFolderId = targetFolderId,
            expiresAt = expiresAt,
        )

    override suspend fun upsertByHash(newClip: ClipEntity): Long =
        databaseProvider.getDatabase().clipDao().upsertByHash(newClip)

    override suspend fun deleteAll(): Int =
        databaseProvider.getDatabase().clipDao().deleteAll()

    override suspend fun getAll(): List<ClipEntity> =
        databaseProvider.getDatabase().clipDao().getAll()
}
