package com.clipvault.app.features.vault

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicLong

class FakeVaultRepository : VaultRepository {

    var isLocked: Boolean = false
    private val nextId = AtomicLong(1L)
    private val entries = LinkedHashMap<Long, VaultEntry>()
    private val trashedIds = LinkedHashSet<Long>()
    private val corruptedIds = LinkedHashSet<Long>()

    private val version = AtomicLong(0L)
    private val entriesState = MutableStateFlow(0L)
    override val changeVersion: StateFlow<Long> get() = entriesState

    fun clear() {
        entries.clear()
        trashedIds.clear()
        corruptedIds.clear()
        notifyChanged()
    }

    fun setCorrupted(id: Long, corrupted: Boolean) {
        if (corrupted) corruptedIds.add(id) else corruptedIds.remove(id)
        notifyChanged()
    }

    private fun notifyChanged() {
        entriesState.value = version.incrementAndGet()
    }

    override suspend fun createEntry(
        type: VaultEntryType,
        title: String,
        payload: VaultPayload,
        folderId: Long?,
    ): VaultResult<Long> {
        if (isLocked) return VaultResult.Locked
        val id = nextId.getAndIncrement()
        val entry = VaultEntry(
            id = id,
            type = type,
            title = title,
            payload = payload,
            folderId = folderId,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        entries[id] = entry
        notifyChanged()
        return VaultResult.Success(id)
    }

    override suspend fun getEntry(id: Long, markUsed: Boolean): VaultResult<VaultEntry> {
        if (isLocked) return VaultResult.Locked
        if (corruptedIds.contains(id)) return VaultResult.Failure(VaultError.Corrupted)
        val entry = entries[id] ?: return VaultResult.NotFound

        val result = if (markUsed) {
            val updated = entry.copy(lastUsedAt = System.currentTimeMillis())
            entries[id] = updated
            notifyChanged()
            updated
        } else {
            entry
        }
        return VaultResult.Success(result)
    }

    override suspend fun updateEntry(entry: VaultEntry): VaultResult<Unit> {
        if (isLocked) return VaultResult.Locked
        entries[entry.id] = entry.copy(updatedAt = System.currentTimeMillis())
        notifyChanged()
        return VaultResult.Success(Unit)
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean): VaultResult<Unit> {
        if (isLocked) return VaultResult.Locked
        val entry = entries[id] ?: return VaultResult.NotFound
        entries[id] = entry.copy(isFavorite = isFavorite, updatedAt = System.currentTimeMillis())
        notifyChanged()
        return VaultResult.Success(Unit)
    }

    override suspend fun moveToTrash(ids: List<Long>): VaultResult<Unit> {
        if (isLocked) return VaultResult.Locked
        trashedIds.addAll(ids)
        notifyChanged()
        return VaultResult.Success(Unit)
    }

    override suspend fun restore(ids: List<Long>): VaultResult<Unit> {
        if (isLocked) return VaultResult.Locked
        trashedIds.removeAll(ids.toSet())
        notifyChanged()
        return VaultResult.Success(Unit)
    }

    override suspend fun deletePermanently(ids: List<Long>): VaultResult<Unit> {
        if (isLocked) return VaultResult.Locked
        ids.forEach {
            entries.remove(it)
            trashedIds.remove(it)
            corruptedIds.remove(it)
        }
        notifyChanged()
        return VaultResult.Success(Unit)
    }

    override suspend fun emptyTrash(): VaultResult<Unit> {
        if (isLocked) return VaultResult.Locked
        val toDelete = trashedIds.toList()
        deletePermanently(toDelete)
        return VaultResult.Success(Unit)
    }

    override suspend fun search(titleQuery: String): VaultResult<List<VaultEntrySummary>> {
        if (isLocked) return VaultResult.Locked
        val query = titleQuery.trim().lowercase()
        val list = entries.values
            .filter { !trashedIds.contains(it.id) && it.title.lowercase().contains(query) }
            .map { toSummary(it) }
        return VaultResult.Success(list)
    }

    override fun observeSummaries(
        type: VaultEntryType?,
        favoritesOnly: Boolean,
    ): Flow<VaultResult<List<VaultEntrySummary>>> {
        return entriesState.map {
            if (isLocked) {
                VaultResult.Locked
            } else {
                val list = entries.values
                    .filter { !trashedIds.contains(it.id) }
                    .filter { type == null || it.type == type }
                    .filter { !favoritesOnly || it.isFavorite }
                    .map { toSummary(it) }
                VaultResult.Success(list)
            }
        }
    }

    override fun observeTrash(): Flow<VaultResult<List<VaultEntrySummary>>> {
        return entriesState.map {
            if (isLocked) {
                VaultResult.Locked
            } else {
                val list = entries.values
                    .filter { trashedIds.contains(it.id) }
                    .map { toSummary(it) }
                VaultResult.Success(list)
            }
        }
    }

    override fun observeCounts(): Flow<VaultResult<Map<VaultEntryType, Int>>> {
        return entriesState.map {
            if (isLocked) {
                VaultResult.Locked
            } else {
                val active = entries.values.filter { !trashedIds.contains(it.id) }
                val counts = VaultEntryType.entries.associateWith { t ->
                    active.count { it.type == t }
                }
                VaultResult.Success(counts)
            }
        }
    }

    override suspend fun runMaintenance(trashRetentionDays: Int): VaultResult<Int> {
        return VaultResult.Success(0)
    }

    private fun determineSubtitle(type: VaultEntryType, payload: VaultPayload): String? = when (type) {
        VaultEntryType.LOGIN -> VaultMasking.maskUsername((payload as? LoginPayload)?.username)
        VaultEntryType.CARD -> VaultMasking.maskCardNumber((payload as? CardPayload)?.number)
        VaultEntryType.WIFI -> VaultMasking.maskWifi((payload as? WifiPayload)?.ssid)
        VaultEntryType.IDENTITY -> VaultMasking.maskIdentity((payload as? IdentityPayload)?.label)
        VaultEntryType.SECURE_NOTE -> null
    }

    private fun toSummary(entry: VaultEntry): VaultEntrySummary = VaultEntrySummary(
        id = entry.id,
        type = entry.type,
        title = entry.title,
        subtitle = determineSubtitle(entry.type, entry.payload),
        isFavorite = entry.isFavorite,
        updatedAt = entry.updatedAt,
        folderId = entry.folderId,
        isCorrupted = corruptedIds.contains(entry.id),
    )
}

