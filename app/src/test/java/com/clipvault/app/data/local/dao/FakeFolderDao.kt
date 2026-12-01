package com.clipvault.app.data.local.dao

import com.clipvault.app.data.local.entity.FolderEntity
import com.clipvault.app.features.folders.FolderScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicLong

class FakeFolderDao : FolderDao {

    var clipDao: com.clipvault.app.data.local.FakeClipDao? = null
    var templateDao: FakeTemplateDao? = null
    var vaultDao: FakeVaultDao? = null

    private val folders = mutableMapOf<Long, FolderEntity>()
    private val nextId = AtomicLong(1L)
    private val foldersFlow = MutableStateFlow<List<FolderEntity>>(emptyList())

    val clipCountsByFolder = mutableMapOf<Long, Int>()
    var clipNoFolderCount = 0

    val templateCountsByFolder = mutableMapOf<Long, Int>()
    var templateNoFolderCount = 0

    val vaultCountsByFolder = mutableMapOf<Long, Int>()
    var vaultNoFolderCount = 0

    var protectedClipsInFolderCount = 0

    private fun emit() {
        foldersFlow.value = folders.values.toList()
    }

    override fun observeByScope(scope: FolderScope): Flow<List<FolderEntity>> =
        foldersFlow.map { list ->
            list.filter { it.scope == scope }
                .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }

    override fun getById(id: Long): Flow<FolderEntity?> =
        foldersFlow.map { folders[id] }

    override suspend fun getByIdSync(id: Long): FolderEntity? = folders[id]

    override suspend fun getByScopeSync(scope: FolderScope): List<FolderEntity> =
        folders.values.filter { it.scope == scope }
            .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    override suspend fun insert(folder: FolderEntity): Long {
        val id = if (folder.id > 0) folder.id else nextId.getAndIncrement()
        val assigned = folder.copy(id = id)
        folders[id] = assigned
        emit()
        return id
    }

    override suspend fun update(folder: FolderEntity): Int {
        if (!folders.containsKey(folder.id)) return 0
        folders[folder.id] = folder
        emit()
        return 1
    }

    override suspend fun delete(id: Long): Int {
        val removed = folders.remove(id) != null
        if (removed) {
            clipCountsByFolder.remove(id)
            templateCountsByFolder.remove(id)
            vaultCountsByFolder.remove(id)
            emit()
            return 1
        }
        return 0
    }

    override suspend fun deleteByScope(scope: FolderScope): Int {
        val toRemove = folders.values.filter { it.scope == scope }.map { it.id }
        var count = 0
        for (id in toRemove) {
            if (folders.remove(id) != null) {
                clipCountsByFolder.remove(id)
                templateCountsByFolder.remove(id)
                vaultCountsByFolder.remove(id)
                count++
            }
        }
        if (count > 0) emit()
        return count
    }

    override suspend fun updateSortOrder(id: Long, sortOrder: Int): Int {
        val existing = folders[id] ?: return 0
        folders[id] = existing.copy(sortOrder = sortOrder)
        emit()
        return 1
    }

    override suspend fun updateOrder(orders: List<FolderOrderUpdate>): Int {
        var count = 0
        for (order in orders) {
            count += updateSortOrder(order.id, order.sortOrder)
        }
        return count
    }

    override suspend fun count(scope: FolderScope): Int =
        folders.values.count { it.scope == scope }

    override fun countFlow(scope: FolderScope): Flow<Int> =
        foldersFlow.map { list -> list.count { it.scope == scope } }

    override suspend fun existsByName(scope: FolderScope, name: String, excludeId: Long?): Boolean {
        return folders.values.any {
            it.scope == scope &&
                it.name.equals(name, ignoreCase = true) &&
                (excludeId == null || it.id != excludeId)
        }
    }

    override fun observeClipFolderCounts(): Flow<List<FolderItemCount>> =
        foldersFlow.map {
            clipCountsByFolder.map { (fId, count) -> FolderItemCount(fId, count) }
        }

    override fun observeClipNoFolderCount(): Flow<Int> =
        foldersFlow.map { clipNoFolderCount }

    override fun observeTemplateFolderCounts(): Flow<List<FolderItemCount>> =
        foldersFlow.map {
            templateCountsByFolder.map { (fId, count) -> FolderItemCount(fId, count) }
        }

    override fun observeTemplateNoFolderCount(): Flow<Int> =
        foldersFlow.map { templateNoFolderCount }

    override fun observeVaultFolderCounts(): Flow<List<FolderItemCount>> =
        foldersFlow.map {
            vaultCountsByFolder.map { (fId, count) -> FolderItemCount(fId, count) }
        }

    override fun observeVaultNoFolderCount(): Flow<Int> =
        foldersFlow.map { vaultNoFolderCount }

    override suspend fun countClipsInFolder(folderId: Long): Int =
        clipDao?.allClips?.count { it.folderId == folderId } ?: (clipCountsByFolder[folderId] ?: 0)

    override suspend fun countProtectedClipsInFolder(folderId: Long): Int =
        clipDao?.allClips?.count { it.folderId == folderId && (it.isPinned || it.isFavorite) }
            ?: protectedClipsInFolderCount

    override suspend fun countTemplatesInFolder(folderId: Long): Int =
        templateDao?.allTemplates?.count { it.folderId == folderId }
            ?: (templateCountsByFolder[folderId] ?: 0)

    override suspend fun countVaultEntriesInFolder(folderId: Long): Int =
        vaultDao?.allEntries?.count { it.folderId == folderId } ?: (vaultCountsByFolder[folderId] ?: 0)

    override suspend fun repairClipFolderIntegrity(): Int {
        val validIds = folders.keys
        val orphans = clipDao?.allClips?.filter {
            it.folderId != null && it.folderId !in validIds
        } ?: emptyList()
        for (orphan in orphans) {
            clipDao?.update(orphan.copy(folderId = null))
        }
        return orphans.size
    }

    override suspend fun repairTemplateFolderIntegrity(): Int {
        val validIds = folders.keys
        val orphans = templateDao?.allTemplates?.filter {
            it.folderId != null && it.folderId !in validIds
        } ?: emptyList()
        for (orphan in orphans) {
            templateDao?.update(orphan.copy(folderId = null))
        }
        return orphans.size
    }

    override suspend fun repairVaultFolderIntegrity(): Int {
        val validIds = folders.keys
        val orphans = vaultDao?.allEntries?.filter {
            it.folderId != null && it.folderId !in validIds
        } ?: emptyList()
        for (orphan in orphans) {
            vaultDao?.update(orphan.copy(folderId = null))
        }
        return orphans.size
    }
}
