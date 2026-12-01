package com.clipvault.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.entity.TemplateEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Data access object for the "templates" table.
 */
@Dao
@Suppress("TooManyFunctions")
interface TemplateDao {

    @Query("SELECT * FROM templates ORDER BY isFavorite DESC, updatedAt DESC")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE isFavorite = 1 ORDER BY updatedAt DESC")
    fun observeFavorites(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE folderId = :folderId ORDER BY isFavorite DESC, updatedAt DESC")
    fun observeByFolder(folderId: Long): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE folderId IS NULL ORDER BY isFavorite DESC, updatedAt DESC")
    fun observeNoFolder(): Flow<List<TemplateEntity>>

    @Query(
        """
        SELECT * FROM templates
        ORDER BY isFavorite DESC, COALESCE(lastUsedAt, updatedAt) DESC
        LIMIT :limit
        """,
    )
    fun observeRecent(limit: Int): Flow<List<TemplateEntity>>

    @Query(
        """
        SELECT * FROM templates
        WHERE title LIKE '%' || :query || '%' OR body LIKE '%' || :query || '%'
        ORDER BY isFavorite DESC, updatedAt DESC
        """,
    )
    fun search(query: String): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE id = :id LIMIT 1")
    fun getById(id: Long): Flow<TemplateEntity?>

    @Query("SELECT * FROM templates WHERE id = :id LIMIT 1")
    suspend fun getByIdSync(id: Long): TemplateEntity?

    @Query("SELECT * FROM templates ORDER BY id ASC")
    suspend fun getAllSync(): List<TemplateEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<TemplateEntity>): List<Long>

    @Update
    suspend fun update(entity: TemplateEntity): Int

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("DELETE FROM templates")
    suspend fun deleteAll(): Int

    @Query("SELECT COUNT(*) FROM templates")
    suspend fun getCount(): Int

    @Query(
        """
        UPDATE templates
        SET useCount = useCount + 1,
            lastUsedAt = :timestamp
        WHERE id = :id
        """,
    )
    suspend fun markUsed(id: Long, timestamp: Long): Int

    @Query(
        """
        UPDATE templates
        SET isFavorite = :isFavorite,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long): Int

    @Query("UPDATE templates SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolder(folderId: Long): Int

    @Query("UPDATE templates SET folderId = :folderId WHERE id IN (:ids)")
    suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int
}

/**
 * Thread-safe delegating [TemplateDao] routing database operations through [DatabaseProvider]
 * once the SQLCipher database reaches [DatabaseState.Ready].
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions")
class DelegatingTemplateDao @Inject constructor(
    private val databaseProvider: DatabaseProvider,
) : TemplateDao {

    override fun observeAll(): Flow<List<TemplateEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.templateDao().observeAll()
        }

    override fun observeFavorites(): Flow<List<TemplateEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.templateDao().observeFavorites()
        }

    override fun observeByFolder(folderId: Long): Flow<List<TemplateEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.templateDao().observeByFolder(folderId)
        }

    override fun observeNoFolder(): Flow<List<TemplateEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.templateDao().observeNoFolder()
        }

    override fun observeRecent(limit: Int): Flow<List<TemplateEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.templateDao().observeRecent(limit)
        }

    override fun search(query: String): Flow<List<TemplateEntity>> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.templateDao().search(query)
        }

    override fun getById(id: Long): Flow<TemplateEntity?> =
        databaseProvider.state.filterIsInstance<DatabaseState.Ready>().flatMapLatest {
            it.database.templateDao().getById(id)
        }

    override suspend fun getByIdSync(id: Long): TemplateEntity? =
        databaseProvider.getDatabase().templateDao().getByIdSync(id)

    override suspend fun getAllSync(): List<TemplateEntity> =
        databaseProvider.getDatabase().templateDao().getAllSync()

    override suspend fun insert(entity: TemplateEntity): Long =
        databaseProvider.getDatabase().templateDao().insert(entity)

    override suspend fun insertAll(entities: List<TemplateEntity>): List<Long> =
        databaseProvider.getDatabase().templateDao().insertAll(entities)

    override suspend fun update(entity: TemplateEntity): Int =
        databaseProvider.getDatabase().templateDao().update(entity)

    override suspend fun delete(id: Long): Int =
        databaseProvider.getDatabase().templateDao().delete(id)

    override suspend fun deleteAll(): Int =
        databaseProvider.getDatabase().templateDao().deleteAll()

    override suspend fun getCount(): Int =
        databaseProvider.getDatabase().templateDao().getCount()

    override suspend fun markUsed(id: Long, timestamp: Long): Int =
        databaseProvider.getDatabase().templateDao().markUsed(id, timestamp)

    override suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long): Int =
        databaseProvider.getDatabase().templateDao().setFavorite(id, isFavorite, updatedAt)

    override suspend fun clearFolder(folderId: Long): Int =
        databaseProvider.getDatabase().templateDao().clearFolder(folderId)

    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int =
        databaseProvider.getDatabase().templateDao().moveToFolder(ids, folderId)
}

