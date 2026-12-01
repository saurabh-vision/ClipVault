package com.clipvault.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.entity.VaultEntryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight projection of table "vault_entries" for fast list querying without decrypting payloads.
 */
data class VaultEntrySummaryRow(
    val id: Long,
    val type: VaultEntryType,
    val title: String,
    val subtitle: String?,
    val isFavorite: Boolean,
    val updatedAt: Long,
    val folderId: Long?,
) {
    fun toSummary(isCorrupted: Boolean = false): VaultEntrySummary =
        VaultEntrySummary(
            id = id,
            type = type,
            title = title,
            subtitle = subtitle,
            isFavorite = isFavorite,
            updatedAt = updatedAt,
            folderId = folderId,
            isCorrupted = isCorrupted,
        )
}

/**
 * Per-type aggregate count projection.
 */
data class VaultTypeCount(
    val type: VaultEntryType,
    val count: Int,
)

/**
 * Data access object for encrypted vault entries in "vault_entries".
 */
@Dao
@Suppress("TooManyFunctions")
interface VaultDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: VaultEntryEntity): Long

    @Update
    suspend fun update(entity: VaultEntryEntity): Int

    @Query(
        """
        UPDATE vault_entries
        SET payloadBlob = :payloadBlob,
            payloadVersion = :payloadVersion,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateBlob(
        id: Long,
        payloadBlob: ByteArray,
        payloadVersion: Int,
        updatedAt: Long,
    ): Int

    @Query("SELECT * FROM vault_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VaultEntryEntity?

    @Query(
        """
        SELECT id, type, title, subtitle, isFavorite, updatedAt, folderId
        FROM vault_entries
        WHERE (:includeTrashed = 1 OR deletedAt IS NULL)
          AND (:type IS NULL OR type = :type)
          AND (:favoritesOnly = 0 OR isFavorite = 1)
        ORDER BY isFavorite DESC, title COLLATE NOCASE ASC
        """,
    )
    fun observeSummaries(
        type: VaultEntryType? = null,
        favoritesOnly: Boolean = false,
        includeTrashed: Boolean = false,
    ): Flow<List<VaultEntrySummaryRow>>

    @Query(
        """
        SELECT id, type, title, subtitle, isFavorite, updatedAt, folderId
        FROM vault_entries
        WHERE (:includeTrashed = 1 OR deletedAt IS NULL)
          AND (:type IS NULL OR type = :type)
          AND (:favoritesOnly = 0 OR isFavorite = 1)
          AND (:filterFolder = 0 OR (:folderId IS NULL AND folderId IS NULL) OR folderId = :folderId)
        ORDER BY isFavorite DESC, title COLLATE NOCASE ASC
        """,
    )
    fun observeSummariesWithFolder(
        type: VaultEntryType? = null,
        favoritesOnly: Boolean = false,
        includeTrashed: Boolean = false,
        filterFolder: Boolean = false,
        folderId: Long? = null,
    ): Flow<List<VaultEntrySummaryRow>>

    @Query("UPDATE vault_entries SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolder(folderId: Long): Int

    @Query("UPDATE vault_entries SET folderId = :folderId WHERE id IN (:ids)")
    suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int

    @Query(
        """
        SELECT id, type, title, subtitle, isFavorite, updatedAt, folderId
        FROM vault_entries
        WHERE deletedAt IS NOT NULL
        ORDER BY deletedAt DESC
        """,
    )
    fun observeTrash(): Flow<List<VaultEntrySummaryRow>>

    @Query(
        """
        SELECT type, COUNT(*) as count
        FROM vault_entries
        WHERE deletedAt IS NULL
        GROUP BY type
        """,
    )
    fun observeCounts(): Flow<List<VaultTypeCount>>

    @Query(
        """
        SELECT id, type, title, subtitle, isFavorite, updatedAt, folderId
        FROM vault_entries
        WHERE deletedAt IS NULL AND title LIKE :escapedPattern ESCAPE '\'
        ORDER BY isFavorite DESC, title COLLATE NOCASE ASC
        """,
    )
    suspend fun searchByTitle(escapedPattern: String): List<VaultEntrySummaryRow>

    @Query(
        """
        UPDATE vault_entries
        SET isFavorite = :isFavorite,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long): Int

    @Query("UPDATE vault_entries SET lastUsedAt = :lastUsedAt WHERE id = :id")
    suspend fun markUsed(id: Long, lastUsedAt: Long): Int

    @Query("UPDATE vault_entries SET deletedAt = :deletedAt WHERE id IN (:ids)")
    suspend fun moveToTrash(ids: List<Long>, deletedAt: Long): Int

    @Query("UPDATE vault_entries SET deletedAt = NULL, updatedAt = :updatedAt WHERE id IN (:ids)")
    suspend fun restore(ids: List<Long>, updatedAt: Long): Int

    @Query("DELETE FROM vault_entries WHERE id IN (:ids)")
    suspend fun deletePermanently(ids: List<Long>): Int

    @Query("DELETE FROM vault_entries WHERE deletedAt IS NOT NULL")
    suspend fun emptyTrash(): Int

    @Query("DELETE FROM vault_entries WHERE deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun deleteTrashedBefore(cutoff: Long): Int

    /**
     * Retrieves all vault entries for key rotation or encrypted backups.
     * Payloads remain fully encrypted.
     */
    @Query("SELECT * FROM vault_entries ORDER BY id ASC")
    suspend fun getAllForReencryption(): List<VaultEntryEntity>

    @Query("DELETE FROM vault_entries")
    suspend fun deleteAll(): Int
}

/**
 * Thread-safe delegating [VaultDao] routing database operations through [DatabaseProvider]
 * once the SQLCipher database reaches [DatabaseState.Ready].
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions")
class DelegatingVaultDao @Inject constructor(
    private val databaseProvider: DatabaseProvider,
) : VaultDao {

    override suspend fun insert(entity: VaultEntryEntity): Long =
        databaseProvider.getDatabase().vaultDao().insert(entity)

    override suspend fun update(entity: VaultEntryEntity): Int =
        databaseProvider.getDatabase().vaultDao().update(entity)

    override suspend fun updateBlob(
        id: Long,
        payloadBlob: ByteArray,
        payloadVersion: Int,
        updatedAt: Long,
    ): Int =
        databaseProvider.getDatabase().vaultDao().updateBlob(id, payloadBlob, payloadVersion, updatedAt)

    override suspend fun getById(id: Long): VaultEntryEntity? =
        databaseProvider.getDatabase().vaultDao().getById(id)

    override fun observeSummaries(
        type: VaultEntryType?,
        favoritesOnly: Boolean,
        includeTrashed: Boolean,
    ): Flow<List<VaultEntrySummaryRow>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.vaultDao().observeSummaries(type, favoritesOnly, includeTrashed)
        }

    override fun observeSummariesWithFolder(
        type: VaultEntryType?,
        favoritesOnly: Boolean,
        includeTrashed: Boolean,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<VaultEntrySummaryRow>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.vaultDao().observeSummariesWithFolder(
                type,
                favoritesOnly,
                includeTrashed,
                filterFolder,
                folderId,
            )
        }

    override suspend fun clearFolder(folderId: Long): Int =
        databaseProvider.getDatabase().vaultDao().clearFolder(folderId)

    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int =
        databaseProvider.getDatabase().vaultDao().moveToFolder(ids, folderId)

    override fun observeTrash(): Flow<List<VaultEntrySummaryRow>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.vaultDao().observeTrash()
        }

    override fun observeCounts(): Flow<List<VaultTypeCount>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.vaultDao().observeCounts()
        }

    override suspend fun searchByTitle(escapedPattern: String): List<VaultEntrySummaryRow> =
        databaseProvider.getDatabase().vaultDao().searchByTitle(escapedPattern)

    override suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long): Int =
        databaseProvider.getDatabase().vaultDao().setFavorite(id, isFavorite, updatedAt)

    override suspend fun markUsed(id: Long, lastUsedAt: Long): Int =
        databaseProvider.getDatabase().vaultDao().markUsed(id, lastUsedAt)

    override suspend fun moveToTrash(ids: List<Long>, deletedAt: Long): Int =
        databaseProvider.getDatabase().vaultDao().moveToTrash(ids, deletedAt)

    override suspend fun restore(ids: List<Long>, updatedAt: Long): Int =
        databaseProvider.getDatabase().vaultDao().restore(ids, updatedAt)

    override suspend fun deletePermanently(ids: List<Long>): Int =
        databaseProvider.getDatabase().vaultDao().deletePermanently(ids)

    override suspend fun emptyTrash(): Int =
        databaseProvider.getDatabase().vaultDao().emptyTrash()

    override suspend fun deleteTrashedBefore(cutoff: Long): Int =
        databaseProvider.getDatabase().vaultDao().deleteTrashedBefore(cutoff)

    override suspend fun getAllForReencryption(): List<VaultEntryEntity> =
        databaseProvider.getDatabase().vaultDao().getAllForReencryption()

    override suspend fun deleteAll(): Int =
        databaseProvider.getDatabase().vaultDao().deleteAll()
}
