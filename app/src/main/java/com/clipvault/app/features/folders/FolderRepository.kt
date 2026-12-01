package com.clipvault.app.features.folders

import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.TransactionRunner
import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.dao.FolderDao
import com.clipvault.app.data.local.dao.FolderOrderUpdate
import com.clipvault.app.data.local.dao.TemplateDao
import com.clipvault.app.data.local.dao.VaultDao
import com.clipvault.app.data.local.entity.FolderEntity
import com.clipvault.app.features.rules.RuleAction
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository interface for managing user-defined organizational folders.
 */
@Suppress("TooManyFunctions")
interface FolderRepository {
    fun observeFolders(scope: FolderScope): Flow<List<Folder>>
    fun observeFoldersWithCounts(scope: FolderScope): Flow<List<FolderWithCount>>
    fun observeNoFolderCount(scope: FolderScope): Flow<Int>
    fun getFolder(id: Long): Flow<Folder?>
    suspend fun getFolderSync(id: Long): Folder?
    suspend fun createFolder(scope: FolderScope, name: String, iconKey: String, colorHex: String): Result<Folder>
    suspend fun updateFolder(id: Long, name: String, iconKey: String, colorHex: String): Result<Folder>
    suspend fun deleteFolder(id: Long): Result<FolderDeleteSummary>
    suspend fun reorderFolders(scope: FolderScope, orderedIds: List<Long>): Result<Unit>
    suspend fun moveItems(scope: FolderScope, itemIds: List<Long>, folderId: Long?): Result<Int>
    suspend fun addSuggestedFolders(scope: FolderScope): Result<Int>
    suspend fun repairFolderIntegrity(): IntegrityRepairResult
}

/**
 * Production implementation of [FolderRepository] backed by Room database and SQLCipher transactions.
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList", "TooManyFunctions")
class DefaultFolderRepository @Inject constructor(
    private val folderDao: FolderDao,
    private val clipDao: ClipDao,
    private val templateDao: TemplateDao,
    private val vaultDao: VaultDao,
    private val transactionRunner: TransactionRunner,
    private val timeProvider: TimeProvider,
    private val lockManager: LockManager,
    private val capturePreferences: CapturePreferences? = null,
) : FolderRepository {

    override fun observeFolders(scope: FolderScope): Flow<List<Folder>> {
        if (scope == FolderScope.VAULT) {
            return lockManager.state.flatMapLatest { lockState ->
                if (lockState is LockState.Unlocked) {
                    folderDao.observeByScope(scope).map { list -> list.map { it.toDomain() } }
                } else {
                    flowOf(emptyList())
                }
            }
        }
        return folderDao.observeByScope(scope).map { list -> list.map { it.toDomain() } }
    }

    override fun observeFoldersWithCounts(scope: FolderScope): Flow<List<FolderWithCount>> {
        val foldersFlow = observeFolders(scope)

        val countsFlow: Flow<Map<Long, Int>> = when (scope) {
            FolderScope.CLIPS -> folderDao.observeClipFolderCounts().map { list ->
                list.associate { it.folderId to it.count }
            }
            FolderScope.TEMPLATES -> folderDao.observeTemplateFolderCounts().map { list ->
                list.associate { it.folderId to it.count }
            }
            FolderScope.VAULT -> lockManager.state.flatMapLatest { lockState ->
                if (lockState is LockState.Unlocked) {
                    folderDao.observeVaultFolderCounts().map { list ->
                        list.associate { it.folderId to it.count }
                    }
                } else {
                    flowOf(emptyMap())
                }
            }
        }

        return combine(foldersFlow, countsFlow) { folders, counts ->
            folders.map { folder ->
                FolderWithCount(
                    folder = folder,
                    count = counts[folder.id] ?: 0,
                )
            }
        }
    }

    override fun observeNoFolderCount(scope: FolderScope): Flow<Int> {
        return when (scope) {
            FolderScope.CLIPS -> folderDao.observeClipNoFolderCount()
            FolderScope.TEMPLATES -> folderDao.observeTemplateNoFolderCount()
            FolderScope.VAULT -> lockManager.state.flatMapLatest { lockState ->
                if (lockState is LockState.Unlocked) {
                    folderDao.observeVaultNoFolderCount()
                } else {
                    flowOf(0)
                }
            }
        }
    }

    override fun getFolder(id: Long): Flow<Folder?> {
        return folderDao.getById(id).map { it?.toDomain() }
    }

    override suspend fun getFolderSync(id: Long): Folder? {
        return folderDao.getByIdSync(id)?.toDomain()
    }

    override suspend fun createFolder(
        scope: FolderScope,
        name: String,
        iconKey: String,
        colorHex: String,
    ): Result<Folder> {
        if (scope == FolderScope.VAULT && lockManager.state.value !is LockState.Unlocked) {
            return Result.failure(IllegalStateException("Vault is locked"))
        }

        val existing = folderDao.getByScopeSync(scope)
        val existingNames = existing.map { it.name.lowercase() }.toSet()

        val errors = FolderValidation.validate(
            name = name,
            iconKey = iconKey,
            colorHex = colorHex,
            existingNamesLower = existingNames,
            currentFolderCount = existing.size,
            isEdit = false,
        )
        if (errors.isNotEmpty()) {
            return Result.failure(FolderValidationException(errors))
        }

        val now = timeProvider.nowMillis()
        val normalizedHex = FolderColors.parseAndNormalizeHex(colorHex) ?: FolderColors.DEFAULT_HEX
        val sortOrder = existing.maxOfOrNull { it.sortOrder + 1 } ?: 0

        val entity = FolderEntity(
            id = 0L,
            scope = scope,
            name = name.trim(),
            iconKey = iconKey.trim().lowercase(),
            colorHex = normalizedHex,
            sortOrder = sortOrder,
            createdAt = now,
            updatedAt = now,
        )

        return runCatching {
            val id = folderDao.insert(entity)
            entity.copy(id = id).toDomain()
        }
    }

    override suspend fun updateFolder(
        id: Long,
        name: String,
        iconKey: String,
        colorHex: String,
    ): Result<Folder> {
        val existingFolder = folderDao.getByIdSync(id)
            ?: return Result.failure(NoSuchElementException("Folder with id $id not found"))

        if (existingFolder.scope == FolderScope.VAULT && lockManager.state.value !is LockState.Unlocked) {
            return Result.failure(IllegalStateException("Vault is locked"))
        }

        val siblings = folderDao.getByScopeSync(existingFolder.scope)
        val existingNames = siblings.filter { it.id != id }.map { it.name.lowercase() }.toSet()

        val errors = FolderValidation.validate(
            name = name,
            iconKey = iconKey,
            colorHex = colorHex,
            existingNamesLower = existingNames,
            currentFolderCount = siblings.size,
            isEdit = true,
        )
        if (errors.isNotEmpty()) {
            return Result.failure(FolderValidationException(errors))
        }

        val now = timeProvider.nowMillis()
        val normalizedHex = FolderColors.parseAndNormalizeHex(colorHex) ?: existingFolder.colorHex

        val updated = existingFolder.copy(
            name = name.trim(),
            iconKey = iconKey.trim().lowercase(),
            colorHex = normalizedHex,
            updatedAt = now,
        )

        return runCatching {
            folderDao.update(updated)
            updated.toDomain()
        }
    }

    override suspend fun deleteFolder(id: Long): Result<FolderDeleteSummary> {
        val folder = folderDao.getByIdSync(id)
            ?: return Result.failure(NoSuchElementException("Folder with id $id not found"))

        if (folder.scope == FolderScope.VAULT && lockManager.state.value !is LockState.Unlocked) {
            return Result.failure(IllegalStateException("Vault is locked"))
        }

        val affectedRulesCount = if (folder.scope == FolderScope.CLIPS) {
            countReferencingClipsRules(id)
        } else {
            0
        }

        return runCatching {
            transactionRunner.inTransaction {
                val totalItems: Int
                val protectedCount: Int

                when (folder.scope) {
                    FolderScope.CLIPS -> {
                        totalItems = folderDao.countClipsInFolder(id)
                        protectedCount = folderDao.countProtectedClipsInFolder(id)
                        clipDao.clearFolder(id)
                    }
                    FolderScope.TEMPLATES -> {
                        totalItems = folderDao.countTemplatesInFolder(id)
                        protectedCount = 0
                        templateDao.clearFolder(id)
                    }
                    FolderScope.VAULT -> {
                        totalItems = folderDao.countVaultEntriesInFolder(id)
                        protectedCount = 0
                        vaultDao.clearFolder(id)
                    }
                }

                folderDao.delete(id)

                FolderDeleteSummary(
                    folderId = id,
                    scope = folder.scope,
                    name = folder.name,
                    itemCount = totalItems,
                    affectedProtectedClipsCount = protectedCount,
                    affectedRulesCount = affectedRulesCount,
                )
            }
        }
    }

    private suspend fun countReferencingClipsRules(folderId: Long): Int {
        val prefs = capturePreferences ?: return 0
        val rules = runCatching { prefs.rulesStateFlow.first().rules }.getOrDefault(emptyList())
        return rules.count { rule ->
            rule.actions.any { action ->
                action is RuleAction.MoveToFolder && action.folderId == folderId
            }
        }
    }

    override suspend fun reorderFolders(scope: FolderScope, orderedIds: List<Long>): Result<Unit> {
        if (scope == FolderScope.VAULT && lockManager.state.value !is LockState.Unlocked) {
            return Result.failure(IllegalStateException("Vault is locked"))
        }

        val updates = orderedIds.mapIndexed { index, id ->
            FolderOrderUpdate(id = id, sortOrder = index)
        }

        return runCatching {
            folderDao.updateOrder(updates)
        }
    }

    override suspend fun moveItems(
        scope: FolderScope,
        itemIds: List<Long>,
        folderId: Long?,
    ): Result<Int> {
        if (itemIds.isEmpty()) return Result.success(0)

        if (scope == FolderScope.VAULT && lockManager.state.value !is LockState.Unlocked) {
            return Result.failure(IllegalStateException("Vault is locked"))
        }

        if (folderId != null) {
            val targetFolder = folderDao.getByIdSync(folderId)
                ?: return Result.failure(IllegalArgumentException("Target folder $folderId does not exist"))
            if (targetFolder.scope != scope) {
                val errorMsg = "Folder scope mismatch: ${targetFolder.scope} != $scope"
                return Result.failure(IllegalArgumentException(errorMsg))
            }
        }

        return runCatching {
            when (scope) {
                FolderScope.CLIPS -> clipDao.moveToFolder(itemIds, folderId)
                FolderScope.TEMPLATES -> templateDao.moveToFolder(itemIds, folderId)
                FolderScope.VAULT -> vaultDao.moveToFolder(itemIds, folderId)
            }
        }
    }

    override suspend fun addSuggestedFolders(scope: FolderScope): Result<Int> {
        if (scope == FolderScope.VAULT && lockManager.state.value !is LockState.Unlocked) {
            return Result.failure(IllegalStateException("Vault is locked"))
        }

        val suggestions = when (scope) {
            FolderScope.CLIPS -> listOf(
                Triple("Work", "work", "#1E88E5"),
                Triple("Personal", "home", "#43A047"),
                Triple("Code", "code", "#5E35B1"),
                Triple("Finance", "wallet", "#FB8C00"),
            )
            FolderScope.TEMPLATES -> listOf(
                Triple("Work", "work", "#1E88E5"),
                Triple("Personal", "home", "#43A047"),
                Triple("Customers", "people", "#00ACC1"),
            )
            FolderScope.VAULT -> listOf(
                Triple("Logins", "key", "#1E88E5"),
                Triple("Finance", "wallet", "#FB8C00"),
                Triple("Family", "people", "#E91E63"),
            )
        }

        val existing = folderDao.getByScopeSync(scope)
        val existingNames = existing.map { it.name.lowercase() }.toSet()
        var currentOrder = existing.maxOfOrNull { it.sortOrder + 1 } ?: 0
        var insertedCount = 0

        val now = timeProvider.nowMillis()

        return runCatching {
            for ((name, iconKey, colorHex) in suggestions) {
                if (existing.size + insertedCount >= FolderValidation.MAX_FOLDERS_PER_SCOPE) {
                    break
                }
                if (!existingNames.contains(name.lowercase())) {
                    val entity = FolderEntity(
                        id = 0L,
                        scope = scope,
                        name = name,
                        iconKey = iconKey,
                        colorHex = colorHex,
                        sortOrder = currentOrder++,
                        createdAt = now,
                        updatedAt = now,
                    )
                    folderDao.insert(entity)
                    insertedCount++
                }
            }
            insertedCount
        }
    }

    override suspend fun repairFolderIntegrity(): IntegrityRepairResult {
        val clips = folderDao.repairClipFolderIntegrity()
        val templates = folderDao.repairTemplateFolderIntegrity()
        val vault = folderDao.repairVaultFolderIntegrity()
        return IntegrityRepairResult(
            clipsRepaired = clips,
            templatesRepaired = templates,
            vaultEntriesRepaired = vault,
        )
    }
}
