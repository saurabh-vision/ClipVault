package com.clipvault.app.data.local.dao

import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.data.local.entity.VaultEntryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicLong

class FakeVaultDao : VaultDao {

    private val entries = mutableMapOf<Long, VaultEntryEntity>()
    private val nextId = AtomicLong(1L)
    private val entriesFlow = MutableStateFlow<List<VaultEntryEntity>>(emptyList())

    val allEntries: List<VaultEntryEntity> get() = entries.values.toList()

    private fun emit() {
        entriesFlow.value = entries.values.toList()
    }

    fun snapshot(): Map<Long, VaultEntryEntity> = entries.toMap()

    fun restoreSnapshot(snapshot: Map<Long, VaultEntryEntity>) {
        entries.clear()
        entries.putAll(snapshot)
        emit()
    }

    override suspend fun insert(entity: VaultEntryEntity): Long {
        val id = if (entity.id > 0) entity.id else nextId.getAndIncrement()
        val assigned = entity.copy(id = id)
        entries[id] = assigned
        emit()
        return id
    }

    override suspend fun update(entity: VaultEntryEntity): Int {
        if (!entries.containsKey(entity.id)) return 0
        entries[entity.id] = entity
        emit()
        return 1
    }

    override suspend fun updateBlob(
        id: Long,
        payloadBlob: ByteArray,
        payloadVersion: Int,
        updatedAt: Long,
    ): Int {
        val existing = entries[id] ?: return 0
        entries[id] = existing.copy(
            payloadBlob = payloadBlob,
            payloadVersion = payloadVersion,
            updatedAt = updatedAt,
        )
        emit()
        return 1
    }

    override suspend fun getById(id: Long): VaultEntryEntity? = entries[id]

    override fun observeSummaries(
        type: VaultEntryType?,
        favoritesOnly: Boolean,
        includeTrashed: Boolean,
    ): Flow<List<VaultEntrySummaryRow>> {
        return entriesFlow.map { list ->
            list.filter { entity ->
                (includeTrashed || entity.deletedAt == null) &&
                    (type == null || entity.type == type) &&
                    (!favoritesOnly || entity.isFavorite)
            }
                .sortedWith(
                    compareByDescending<VaultEntryEntity> { it.isFavorite }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
                )
                .map {
                    VaultEntrySummaryRow(
                        id = it.id,
                        type = it.type,
                        title = it.title,
                        subtitle = it.subtitle,
                        isFavorite = it.isFavorite,
                        updatedAt = it.updatedAt,
                        folderId = it.folderId,
                    )
                }
        }
    }

    override fun observeTrash(): Flow<List<VaultEntrySummaryRow>> {
        return entriesFlow.map { list ->
            list.filter { it.deletedAt != null }
                .sortedByDescending { it.deletedAt }
                .map {
                    VaultEntrySummaryRow(
                        id = it.id,
                        type = it.type,
                        title = it.title,
                        subtitle = it.subtitle,
                        isFavorite = it.isFavorite,
                        updatedAt = it.updatedAt,
                        folderId = it.folderId,
                    )
                }
        }
    }

    override fun observeCounts(): Flow<List<VaultTypeCount>> {
        return entriesFlow.map { list ->
            list.filter { it.deletedAt == null }
                .groupBy { it.type }
                .map { (type, items) -> VaultTypeCount(type, items.size) }
        }
    }

    override suspend fun searchByTitle(escapedPattern: String): List<VaultEntrySummaryRow> {
        val inner = if (escapedPattern.startsWith("%") && escapedPattern.endsWith("%") && escapedPattern.length >= 2) {
            escapedPattern.substring(1, escapedPattern.length - 1)
        } else {
            escapedPattern
        }
        val term = inner
            .replace("\\%", "%")
            .replace("\\_", "_")
            .replace("\\\\", "\\")
        return entries.values
            .filter { it.deletedAt == null && it.title.contains(term, ignoreCase = true) }
            .sortedWith(
                compareByDescending<VaultEntryEntity> { it.isFavorite }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            .map {
                VaultEntrySummaryRow(
                    id = it.id,
                    type = it.type,
                    title = it.title,
                    subtitle = it.subtitle,
                    isFavorite = it.isFavorite,
                    updatedAt = it.updatedAt,
                    folderId = it.folderId,
                )
            }
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long): Int {
        val existing = entries[id] ?: return 0
        entries[id] = existing.copy(isFavorite = isFavorite, updatedAt = updatedAt)
        emit()
        return 1
    }

    override suspend fun markUsed(id: Long, lastUsedAt: Long): Int {
        val existing = entries[id] ?: return 0
        entries[id] = existing.copy(lastUsedAt = lastUsedAt)
        emit()
        return 1
    }

    override suspend fun moveToTrash(ids: List<Long>, deletedAt: Long): Int {
        var count = 0
        for (id in ids) {
            val existing = entries[id] ?: continue
            entries[id] = existing.copy(deletedAt = deletedAt)
            count++
        }
        if (count > 0) emit()
        return count
    }

    override suspend fun restore(ids: List<Long>, updatedAt: Long): Int {
        var count = 0
        for (id in ids) {
            val existing = entries[id] ?: continue
            entries[id] = existing.copy(deletedAt = null, updatedAt = updatedAt)
            count++
        }
        if (count > 0) emit()
        return count
    }

    override suspend fun deletePermanently(ids: List<Long>): Int {
        var count = 0
        for (id in ids) {
            if (entries.remove(id) != null) count++
        }
        if (count > 0) emit()
        return count
    }

    override suspend fun emptyTrash(): Int {
        val toRemove = entries.filterValues { it.deletedAt != null }.keys
        for (id in toRemove) {
            entries.remove(id)
        }
        if (toRemove.isNotEmpty()) emit()
        return toRemove.size
    }

    override suspend fun deleteTrashedBefore(cutoff: Long): Int {
        val toRemove = entries.filterValues { it.deletedAt != null && it.deletedAt < cutoff }.keys
        for (id in toRemove) {
            entries.remove(id)
        }
        if (toRemove.isNotEmpty()) emit()
        return toRemove.size
    }

    override suspend fun getAllForReencryption(): List<VaultEntryEntity> =
        entries.values.sortedBy { it.id }

    override suspend fun deleteAll(): Int {
        val count = entries.size
        entries.clear()
        emit()
        return count
    }

    override fun observeSummariesWithFolder(
        type: VaultEntryType?,
        favoritesOnly: Boolean,
        includeTrashed: Boolean,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<VaultEntrySummaryRow>> {
        return entriesFlow.map { list ->
            list.filter { entity ->
                (includeTrashed || entity.deletedAt == null) &&
                    (type == null || entity.type == type) &&
                    (!favoritesOnly || entity.isFavorite) &&
                    (!filterFolder || entity.folderId == folderId)
            }.sortedWith(
                compareByDescending<VaultEntryEntity> { it.isFavorite }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            ).map { entity ->
                VaultEntrySummaryRow(
                    id = entity.id,
                    type = entity.type,
                    title = entity.title,
                    subtitle = entity.subtitle,
                    isFavorite = entity.isFavorite,
                    updatedAt = entity.updatedAt,
                    folderId = entity.folderId,
                )
            }
        }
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
