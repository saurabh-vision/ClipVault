package com.clipvault.app.data.local.dao

import com.clipvault.app.data.local.entity.TemplateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicLong

class FakeTemplateDao : TemplateDao {

    private val entries = mutableMapOf<Long, TemplateEntity>()
    private val nextId = AtomicLong(1L)
    private val entriesFlow = MutableStateFlow<List<TemplateEntity>>(emptyList())

    val allTemplates: List<TemplateEntity> get() = entries.values.toList()

    private fun emit() {
        entriesFlow.value = entries.values.toList()
    }

    override fun observeAll(): Flow<List<TemplateEntity>> =
        entriesFlow.map { list ->
            list.sortedWith(
                compareByDescending<TemplateEntity> { it.isFavorite }
                    .thenByDescending { it.updatedAt },
            )
        }

    override fun observeFavorites(): Flow<List<TemplateEntity>> =
        entriesFlow.map { list ->
            list.filter { it.isFavorite }
                .sortedByDescending { it.updatedAt }
        }

    override fun observeByFolder(folderId: Long): Flow<List<TemplateEntity>> =
        entriesFlow.map { list ->
            list.filter { it.folderId == folderId }
                .sortedWith(
                    compareByDescending<TemplateEntity> { it.isFavorite }
                        .thenByDescending { it.updatedAt },
                )
        }

    override fun observeNoFolder(): Flow<List<TemplateEntity>> =
        entriesFlow.map { list ->
            list.filter { it.folderId == null }
                .sortedWith(
                    compareByDescending<TemplateEntity> { it.isFavorite }
                        .thenByDescending { it.updatedAt },
                )
        }

    override fun observeRecent(limit: Int): Flow<List<TemplateEntity>> =
        entriesFlow.map { list ->
            list.sortedWith(
                compareByDescending<TemplateEntity> { it.isFavorite }
                    .thenByDescending { it.lastUsedAt ?: it.updatedAt },
            ).take(limit)
        }

    override fun search(query: String): Flow<List<TemplateEntity>> =
        entriesFlow.map { list ->
            list.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.body.contains(query, ignoreCase = true)
            }.sortedWith(
                compareByDescending<TemplateEntity> { it.isFavorite }
                    .thenByDescending { it.updatedAt },
            )
        }

    override fun getById(id: Long): Flow<TemplateEntity?> =
        entriesFlow.map { entries[id] }

    override suspend fun getByIdSync(id: Long): TemplateEntity? = entries[id]

    override suspend fun getAllSync(): List<TemplateEntity> = entries.values.toList()

    override suspend fun insert(entity: TemplateEntity): Long {
        val id = if (entity.id > 0) entity.id else nextId.getAndIncrement()
        val assigned = entity.copy(id = id)
        entries[id] = assigned
        emit()
        return id
    }

    override suspend fun insertAll(entities: List<TemplateEntity>): List<Long> {
        return entities.map { insert(it) }
    }

    override suspend fun update(entity: TemplateEntity): Int {
        if (!entries.containsKey(entity.id)) return 0
        entries[entity.id] = entity
        emit()
        return 1
    }

    override suspend fun delete(id: Long): Int {
        val removed = entries.remove(id) != null
        if (removed) emit()
        return if (removed) 1 else 0
    }

    override suspend fun deleteAll(): Int {
        val count = entries.size
        entries.clear()
        emit()
        return count
    }

    override suspend fun getCount(): Int = entries.size

    override suspend fun markUsed(id: Long, timestamp: Long): Int {
        val existing = entries[id] ?: return 0
        entries[id] = existing.copy(
            useCount = existing.useCount + 1,
            lastUsedAt = timestamp,
        )
        emit()
        return 1
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long): Int {
        val existing = entries[id] ?: return 0
        entries[id] = existing.copy(
            isFavorite = isFavorite,
            updatedAt = updatedAt,
        )
        emit()
        return 1
    }

    override suspend fun clearFolder(folderId: Long): Int {
        var count = 0
        for ((id, entity) in entries) {
            if (entity.folderId == folderId) {
                count++
                entries[id] = entity.copy(folderId = null)
            }
        }
        if (count > 0) emit()
        return count
    }

    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int {
        var count = 0
        for (id in ids) {
            val entity = entries[id]
            if (entity != null) {
                count++
                entries[id] = entity.copy(folderId = folderId)
            }
        }
        if (count > 0) emit()
        return count
    }
}

