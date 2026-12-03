package com.clipvault.app.data.local

import com.clipvault.app.data.local.dao.ClipCounts
import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory thread-safe fake implementation of [ClipDao] for fast JVM tests.
 */
@Suppress("TooManyFunctions")
class FakeClipDao : ClipDao {

    private val idCounter = AtomicLong(1L)
    private val clipsMap = MutableStateFlow<Map<Long, ClipEntity>>(emptyMap())

    fun snapshot(): Map<Long, ClipEntity> = clipsMap.value

    fun restoreSnapshot(snapshot: Map<Long, ClipEntity>) {
        clipsMap.value = snapshot
    }

    val allClips: List<ClipEntity> get() = clipsMap.value.values.toList()

    override suspend fun insert(clip: ClipEntity): Long {
        val id = if (clip.id <= 0) idCounter.getAndIncrement() else clip.id
        val entityWithId = clip.copy(id = id)
        clipsMap.update { it + (id to entityWithId) }
        return id
    }

    override suspend fun update(clip: ClipEntity): Int {
        var updated = 0
        clipsMap.update { current ->
            if (current.containsKey(clip.id)) {
                updated = 1
                current + (clip.id to clip)
            } else {
                current
            }
        }
        return updated
    }

    override suspend fun getById(id: Long): ClipEntity? = clipsMap.value[id]

    override suspend fun findActiveByHash(hash: String): ClipEntity? =
        clipsMap.value.values.firstOrNull { it.contentHash == hash && it.deletedAt == null }

    override suspend fun findByHash(hash: String): ClipEntity? =
        clipsMap.value.values.firstOrNull { it.contentHash == hash }

    override fun observeActive(): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values
            .filter { it.deletedAt == null }
            .sortedWith(
                compareByDescending<ClipEntity> { it.isPinned }
                    .thenByDescending { it.updatedAt },
            )
    }

    override fun observeTrash(): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values
            .filter { it.deletedAt != null }
            .sortedByDescending { it.deletedAt }
    }

    override fun observeFavorites(): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values
            .filter { it.isFavorite && it.deletedAt == null }
            .sortedWith(
                compareByDescending<ClipEntity> { it.isPinned }
                    .thenByDescending { it.updatedAt },
            )
    }

    override fun observePinned(): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values
            .filter { it.isPinned && it.deletedAt == null }
            .sortedByDescending { it.updatedAt }
    }

    override fun observeByType(type: ClipType): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values
            .filter { it.type == type && it.deletedAt == null }
            .sortedWith(
                compareByDescending<ClipEntity> { it.isPinned }
                    .thenByDescending { it.updatedAt },
            )
    }

    override fun observeByFolder(folderId: Long): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values
            .filter { it.folderId == folderId && it.deletedAt == null }
            .sortedWith(
                compareByDescending<ClipEntity> { it.isPinned }
                    .thenByDescending { it.updatedAt },
            )
    }

    override fun observeNoFolder(): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values
            .filter { it.folderId == null && it.deletedAt == null }
            .sortedWith(
                compareByDescending<ClipEntity> { it.isPinned }
                    .thenByDescending { it.updatedAt },
            )
    }

    override fun observeCounts(): Flow<ClipCounts> = clipsMap.map { map ->
        val active = map.values.count { it.deletedAt == null }
        val trash = map.values.count { it.deletedAt != null }
        ClipCounts(activeCount = active, trashCount = trash)
    }

    override fun searchActive(
        matchQuery: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values.filter {
            it.deletedAt == null &&
                !it.isSensitive &&
                it.content.contains(matchQuery, ignoreCase = true) &&
                (type == null || it.type == type) &&
                (!favoriteOnly || it.isFavorite) &&
                (minTimestamp == null || it.updatedAt >= minTimestamp)
        }
    }

    override fun searchTrash(
        matchQuery: String,
        type: ClipType?,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values.filter {
            it.deletedAt != null &&
                !it.isSensitive &&
                it.content.contains(matchQuery, ignoreCase = true) &&
                (type == null || it.type == type) &&
                (minTimestamp == null || it.deletedAt!! >= minTimestamp)
        }
    }

    override fun searchLikeActive(
        likePattern: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> = searchActive(likePattern.replace("%", ""), type, favoriteOnly, minTimestamp)

    override fun searchLikeTrash(
        likePattern: String,
        type: ClipType?,
        minTimestamp: Long?,
    ): Flow<List<ClipEntity>> = searchTrash(likePattern.replace("%", ""), type, minTimestamp)

    override suspend fun setPinned(id: Long, pinned: Boolean): Int {
        var affected = 0
        clipsMap.update { current ->
            val existing = current[id]
            if (existing != null) {
                affected = 1
                current + (id to existing.copy(isPinned = pinned))
            } else {
                current
            }
        }
        return affected
    }

    override suspend fun setFavorite(id: Long, favorite: Boolean): Int {
        var affected = 0
        clipsMap.update { current ->
            val existing = current[id]
            if (existing != null) {
                affected = 1
                current + (id to existing.copy(isFavorite = favorite))
            } else {
                current
            }
        }
        return affected
    }

    override suspend fun updateContent(
        id: Long,
        content: String,
        contentHash: String,
        type: ClipType,
        updatedAt: Long,
    ): Int {
        var affected = 0
        clipsMap.update { current ->
            val existing = current[id]
            if (existing != null) {
                affected = 1
                current + (
                    id to existing.copy(
                        content = content,
                        contentHash = contentHash,
                        type = type,
                        updatedAt = updatedAt,
                    )
                )
            } else {
                current
            }
        }
        return affected
    }

    override suspend fun moveToTrash(id: Long, deletedAt: Long): Int = moveToTrash(listOf(id), deletedAt)

    override suspend fun moveToTrash(ids: List<Long>, deletedAt: Long): Int {
        var count = 0
        clipsMap.update { current ->
            val mutable = current.toMutableMap()
            for (id in ids) {
                val existing = mutable[id]
                if (existing != null && existing.deletedAt == null) {
                    mutable[id] = existing.copy(deletedAt = deletedAt)
                    count++
                }
            }
            mutable
        }
        return count
    }

    override suspend fun restore(id: Long): Int = restore(listOf(id))

    override suspend fun restore(ids: List<Long>): Int {
        var count = 0
        clipsMap.update { current ->
            val mutable = current.toMutableMap()
            for (id in ids) {
                val existing = mutable[id]
                if (existing != null && existing.deletedAt != null) {
                    mutable[id] = existing.copy(deletedAt = null)
                    count++
                }
            }
            mutable
        }
        return count
    }

    override suspend fun deletePermanently(id: Long): Int = deletePermanently(listOf(id))

    override suspend fun deletePermanently(ids: List<Long>): Int {
        var count = 0
        clipsMap.update { current ->
            val mutable = current.toMutableMap()
            for (id in ids) {
                if (mutable.remove(id) != null) count++
            }
            mutable
        }
        return count
    }

    override suspend fun emptyTrash(): Int {
        var count = 0
        clipsMap.update { current ->
            val mutable = current.toMutableMap()
            val toRemove = mutable.values.filter { it.deletedAt != null }.map { it.id }
            count = toRemove.size
            toRemove.forEach { mutable.remove(it) }
            mutable
        }
        return count
    }

    override suspend fun deleteTrashedBefore(cutoff: Long): Int {
        var count = 0
        clipsMap.update { current ->
            val mutable = current.toMutableMap()
            val toRemove = mutable.values.filter { it.deletedAt != null && it.deletedAt < cutoff }.map { it.id }
            count = toRemove.size
            toRemove.forEach { mutable.remove(it) }
            mutable
        }
        return count
    }

    override suspend fun moveOldActiveToTrash(cutoff: Long, now: Long): Int {
        var count = 0
        clipsMap.update { current ->
            val mutable = current.toMutableMap()
            for ((id, clip) in current) {
                if (isOldActiveUnprotected(clip, cutoff)) {
                    mutable[id] = clip.copy(deletedAt = now)
                    count++
                }
            }
            mutable
        }
        return count
    }

    private fun isOldActiveUnprotected(clip: ClipEntity, cutoff: Long): Boolean =
        clip.deletedAt == null &&
            !clip.isPinned &&
            !clip.isFavorite &&
            clip.folderId == null &&
            clip.updatedAt <= cutoff

    override suspend fun countOldActiveForHistoryRetention(cutoff: Long): Int =
        clipsMap.value.values.count {
            isOldActiveUnprotected(it, cutoff)
        }

    override suspend fun deleteExpired(now: Long): Int {
        var count = 0
        clipsMap.update { current ->
            val mutable = current.toMutableMap()
            val expiredIds = mutable.values.filter { it.expiresAt != null && it.expiresAt <= now }.map { it.id }
            count = expiredIds.size
            expiredIds.forEach { mutable.remove(it) }
            mutable
        }
        return count
    }

    override suspend fun setExpiresAt(ids: List<Long>, expiresAt: Long?): Int {
        if (ids.isEmpty()) return 0
        val idSet = ids.toSet()
        var count = 0
        clipsMap.update { current ->
            current.mapValues { (id, clip) ->
                if (id in idSet) {
                    count++
                    clip.copy(expiresAt = expiresAt)
                } else {
                    clip
                }
            }
        }
        return count
    }

    override suspend fun markUsed(id: Long, usedAt: Long): Int {
        var affected = 0
        clipsMap.update { current ->
            val existing = current[id]
            if (existing != null) {
                affected = 1
                current + (id to existing.copy(lastUsedAt = usedAt))
            } else {
                current
            }
        }
        return affected
    }

    override suspend fun bumpDuplicate(id: Long, now: Long): Int {
        var affected = 0
        clipsMap.update { current ->
            val existing = current[id]
            if (existing != null) {
                affected = 1
                current + (
                    id to existing.copy(
                        copyCount = existing.copyCount + 1,
                        updatedAt = now,
                        deletedAt = null,
                    )
                )
            } else {
                current
            }
        }
        return affected
    }

    override suspend fun bumpDuplicateWithOptions(
        id: Long,
        now: Long,
        forceSensitive: Boolean,
        targetFolderId: Long?,
        expiresAt: Long?,
    ): Int {
        var affected = 0
        clipsMap.update { current ->
            val existing = current[id]
            if (existing != null) {
                affected = 1
                val newSensitive = existing.isSensitive || forceSensitive
                val newFolderId = existing.folderId ?: targetFolderId
                val newExpiresAt = if (!existing.isPinned && !existing.isFavorite && expiresAt != null) {
                    expiresAt
                } else {
                    existing.expiresAt
                }
                current + (
                    id to existing.copy(
                        copyCount = existing.copyCount + 1,
                        updatedAt = now,
                        lastUsedAt = now,
                        deletedAt = null,
                        isSensitive = newSensitive,
                        folderId = newFolderId,
                        expiresAt = newExpiresAt,
                    )
                )
            } else {
                current
            }
        }
        return affected
    }

    override suspend fun upsertByHash(newClip: ClipEntity): Long {
        val existing = findByHash(newClip.contentHash)
        return if (existing != null) {
            bumpDuplicate(existing.id, newClip.updatedAt)
            existing.id
        } else {
            insert(newClip)
        }
    }

    override suspend fun deleteAll(): Int {
        val count = clipsMap.value.size
        clipsMap.value = emptyMap()
        return count
    }

    override suspend fun getAll(): List<ClipEntity> = clipsMap.value.values.toList()

    override fun searchActiveWithFolder(
        matchQuery: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<ClipEntity>> = clipsMap.map { map ->
        map.values.filter {
            it.deletedAt == null &&
                !it.isSensitive &&
                it.content.contains(matchQuery, ignoreCase = true) &&
                (type == null || it.type == type) &&
                (!favoriteOnly || it.isFavorite) &&
                (minTimestamp == null || it.updatedAt >= minTimestamp) &&
                (!filterFolder || it.folderId == folderId)
        }.sortedWith(
            compareByDescending<ClipEntity> { it.isPinned }
                .thenByDescending { it.updatedAt },
        )
    }

    override fun searchLikeActiveWithFolder(
        likePattern: String,
        type: ClipType?,
        favoriteOnly: Boolean,
        minTimestamp: Long?,
        filterFolder: Boolean,
        folderId: Long?,
    ): Flow<List<ClipEntity>> {
        val query = likePattern.trim('%')
        return clipsMap.map { map ->
            map.values.filter {
                it.deletedAt == null &&
                    it.content.contains(query, ignoreCase = true) &&
                    (type == null || it.type == type) &&
                    (!favoriteOnly || it.isFavorite) &&
                    (minTimestamp == null || it.updatedAt >= minTimestamp) &&
                    (!filterFolder || it.folderId == folderId)
            }.sortedWith(
                compareByDescending<ClipEntity> { it.isPinned }
                    .thenByDescending { it.updatedAt },
            )
        }
    }

    override suspend fun clearFolder(folderId: Long): Int {
        var count = 0
        clipsMap.update { current ->
            current.mapValues { (_, clip) ->
                if (clip.folderId == folderId) {
                    count++
                    clip.copy(folderId = null)
                } else {
                    clip
                }
            }
        }
        return count
    }

    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): Int {
        var count = 0
        clipsMap.update { current ->
            current.mapValues { (id, clip) ->
                if (id in ids) {
                    count++
                    clip.copy(folderId = folderId)
                } else {
                    clip
                }
            }
        }
        return count
    }
}
