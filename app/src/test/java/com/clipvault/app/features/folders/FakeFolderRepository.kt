package com.clipvault.app.features.folders

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class FakeFolderRepository : FolderRepository {

    private val foldersFlow = MutableStateFlow<List<Folder>>(emptyList())
    private val itemCounts = mutableMapOf<Long, Int>() // folderId -> count
    private val unfiledCounts = mutableMapOf(
        FolderScope.CLIPS to 0,
        FolderScope.TEMPLATES to 0,
        FolderScope.VAULT to 0,
    )
    private var nextId = 1L

    fun setItemCount(folderId: Long, count: Int) {
        itemCounts[folderId] = count
    }

    fun setUnfiledCount(scope: FolderScope, count: Int) {
        unfiledCounts[scope] = count
    }

    override fun observeFolders(scope: FolderScope): Flow<List<Folder>> {
        return foldersFlow.map { list ->
            list.filter { it.scope == scope }.sortedBy { it.sortOrder }
        }
    }

    override fun observeFoldersWithCounts(scope: FolderScope): Flow<List<FolderWithCount>> {
        return foldersFlow.map { list ->
            list.filter { it.scope == scope }
                .sortedBy { it.sortOrder }
                .map { folder ->
                    FolderWithCount(folder, itemCounts[folder.id] ?: 0)
                }
        }
    }

    override fun observeNoFolderCount(scope: FolderScope): Flow<Int> {
        return foldersFlow.map {
            unfiledCounts[scope] ?: 0
        }
    }

    override fun getFolder(id: Long): Flow<Folder?> {
        return foldersFlow.map { list -> list.firstOrNull { it.id == id } }
    }

    override suspend fun getFolderSync(id: Long): Folder? {
        return foldersFlow.value.firstOrNull { it.id == id }
    }

    override suspend fun createFolder(
        scope: FolderScope,
        name: String,
        iconKey: String,
        colorHex: String,
    ): Result<Folder> {
        val existing = foldersFlow.value.filter { it.scope == scope }
        val errors = FolderValidation.validate(
            name = name,
            iconKey = iconKey,
            colorHex = colorHex,
            existingNamesLower = existing.map { it.name.lowercase() }.toSet(),
            currentFolderCount = existing.size,
            isEdit = false,
        )
        if (errors.isNotEmpty()) {
            return Result.failure(FolderValidationException(errors))
        }

        val newFolder = Folder(
            id = nextId++,
            scope = scope,
            name = name.trim(),
            iconKey = iconKey,
            colorHex = FolderColors.parseAndNormalizeHex(colorHex) ?: FolderColors.DEFAULT_HEX,
            sortOrder = existing.size,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        foldersFlow.value = foldersFlow.value + newFolder
        return Result.success(newFolder)
    }

    override suspend fun updateFolder(
        id: Long,
        name: String,
        iconKey: String,
        colorHex: String,
    ): Result<Folder> {
        val current = getFolderSync(id) ?: return Result.failure(IllegalArgumentException("Folder $id not found"))
        val existing = foldersFlow.value.filter { it.scope == current.scope && it.id != id }
        val errors = FolderValidation.validate(
            name = name,
            iconKey = iconKey,
            colorHex = colorHex,
            existingNamesLower = existing.map { it.name.lowercase() }.toSet(),
            currentFolderCount = existing.size,
            isEdit = true,
        )
        if (errors.isNotEmpty()) {
            return Result.failure(FolderValidationException(errors))
        }

        val updated = current.copy(
            name = name.trim(),
            iconKey = iconKey,
            colorHex = FolderColors.parseAndNormalizeHex(colorHex) ?: FolderColors.DEFAULT_HEX,
            updatedAt = System.currentTimeMillis(),
        )
        foldersFlow.value = foldersFlow.value.map { if (it.id == id) updated else it }
        return Result.success(updated)
    }

    override suspend fun deleteFolder(id: Long): Result<FolderDeleteSummary> {
        val folder = getFolderSync(id) ?: return Result.failure(IllegalArgumentException("Folder $id not found"))
        val count = itemCounts[id] ?: 0
        foldersFlow.value = foldersFlow.value.filter { it.id != id }
        itemCounts.remove(id)
        val summary = FolderDeleteSummary(
            folderId = folder.id,
            scope = folder.scope,
            name = folder.name,
            itemCount = count,
            affectedProtectedClipsCount = if (folder.scope == FolderScope.CLIPS) count else 0,
            affectedRulesCount = 0,
        )
        return Result.success(summary)
    }

    override suspend fun reorderFolders(scope: FolderScope, orderedIds: List<Long>): Result<Unit> {
        val idToOrder = orderedIds.mapIndexed { index, id -> id to index }.toMap()
        foldersFlow.value = foldersFlow.value.map { folder ->
            if (folder.scope == scope && idToOrder.containsKey(folder.id)) {
                folder.copy(sortOrder = idToOrder[folder.id] ?: folder.sortOrder)
            } else {
                folder
            }
        }
        return Result.success(Unit)
    }

    override suspend fun moveItems(scope: FolderScope, itemIds: List<Long>, folderId: Long?): Result<Int> {
        return Result.success(itemIds.size)
    }

    override suspend fun addSuggestedFolders(scope: FolderScope): Result<Int> {
        val suggestions = when (scope) {
            FolderScope.CLIPS -> listOf(
                Triple("Work", "work", "#1E88E5"),
                Triple("Personal", "home", "#43A047"),
                Triple("Code", "code", "#5E35B1"),
            )
            FolderScope.TEMPLATES -> listOf(
                Triple("Replies", "mail", "#00ACC1"),
                Triple("Notes", "note", "#FB8C00"),
                Triple("Snippets", "code", "#3949AB"),
            )
            FolderScope.VAULT -> listOf(
                Triple("Logins", "key", "#1E88E5"),
                Triple("Finance", "wallet", "#43A047"),
                Triple("Secure Notes", "lock", "#E53935"),
            )
        }
        var added = 0
        for ((name, icon, color) in suggestions) {
            val result = createFolder(scope, name, icon, color)
            if (result.isSuccess) added++
        }
        return Result.success(added)
    }

    override suspend fun repairFolderIntegrity(): IntegrityRepairResult {
        return IntegrityRepairResult(0, 0, 0)
    }
}

