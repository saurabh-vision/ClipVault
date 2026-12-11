package com.clipvault.app.features.clips

import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.SearchQueryBuilder
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.RetentionPreferences
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.data.local.dao.ClipCounts
import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.dao.FolderDao
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.data.local.entity.toDomain
import com.clipvault.app.data.local.entity.toDomainList
import com.clipvault.app.data.local.entity.toEntity
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.rules.RuleApplier
import com.clipvault.app.features.rules.RuleContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result of saving or merging copied clipboard text.
 */
sealed interface SaveResult {
    data class Created(val id: Long) : SaveResult
    data class Merged(val id: Long) : SaveResult
    data object Ignored : SaveResult
}

/**
 * Result counts from background maintenance cleanup.
 */
data class MaintenanceResult(
    val expiredDeleted: Int,
    val trashDeleted: Int,
    val historyTrashed: Int,
) {
    val trashedDeleted: Int get() = trashDeleted
}

/**
 * Optional overrides and rule evaluation context when saving a clip.
 */
data class SaveOptions(
    val expiresAtOverride: Long? = null,
    val forceSensitive: Boolean? = null,
    val folderId: Long? = null,
    val ruleContext: RuleContext? = null,
    val skipRules: Boolean = false,
)

/**
 * Custom runtime exception wrapping database failures to ensure no clip content leaks.
 */
class ClipRepositoryException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/**
 * Single source of truth for clipboard history data operations.
 */
@Suppress("TooManyFunctions")
interface ClipRepository {
    fun observeActive(): Flow<List<Clip>>
    fun observePinned(): Flow<List<Clip>>
    fun observeFavorites(): Flow<List<Clip>>
    fun observeTrash(): Flow<List<Clip>>
    fun observeByType(type: ClipType): Flow<List<Clip>>
    fun observeCounts(): Flow<ClipCounts>

    fun search(
        query: String,
        filter: ClipFilter = ClipFilter.ALL,
        dateFilter: DateFilter = DateFilter.ANY,
    ): Flow<List<Clip>>

    suspend fun saveClip(
        content: String,
        source: ClipSource,
        sourcePackage: String? = null,
        isSensitive: Boolean? = null,
        options: SaveOptions? = null,
    ): SaveResult

    suspend fun setExpiry(
        ids: List<Long>,
        durationMillis: Long?,
    )

    suspend fun setPinned(id: Long, pinned: Boolean)
    suspend fun setFavorite(id: Long, favorite: Boolean)
    suspend fun updateContent(id: Long, newContent: String)
    suspend fun markUsed(id: Long)
    suspend fun moveToTrash(ids: List<Long>)
    suspend fun restore(ids: List<Long>)
    suspend fun deletePermanently(ids: List<Long>)
    suspend fun emptyTrash()
    suspend fun runMaintenance(
        settings: RetentionSettings? = null,
    ): MaintenanceResult

    suspend fun countOldActiveForHistoryRetention(cutoff: Long): Int

    suspend fun getById(id: Long): Clip?

    companion object {
        const val MAX_CONTENT_LENGTH: Int = 100_000
    }
}

/**
 * Production implementation of [ClipRepository].
 *
 * Coordinates Room persistence, regex content classification, duplicate detection,
 * retention policies, clip rules, and lifecycle operations.
 */
@Singleton
@Suppress("TooManyFunctions", "LongParameterList")
class DefaultClipRepository @Inject constructor(
    private val clipDao: ClipDao,
    private val classifier: ClipClassifier,
    private val timeProvider: TimeProvider,
    private val retentionPreferences: RetentionPreferences,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val ruleApplier: RuleApplier? = null,
    private val folderDao: FolderDao? = null,
    private val widgetUpdater: com.clipvault.app.features.quickaccess.WidgetUpdater? = null,
) : ClipRepository {

    private val maintenanceMutex = Mutex()
    private val saveClipMutex = Mutex()

    override fun observeActive(): Flow<List<Clip>> =
        combine(
            clipDao.observeActive(),
            retentionPreferences.retentionSettingsFlow,
        ) { entities, settings ->
            entities
                .filterExpired(settings.autoDeleteExpired, timeProvider.nowMillis())
                .toDomainList()
        }

    override fun observePinned(): Flow<List<Clip>> =
        combine(
            clipDao.observePinned(),
            retentionPreferences.retentionSettingsFlow,
        ) { entities, settings ->
            entities
                .filterExpired(settings.autoDeleteExpired, timeProvider.nowMillis())
                .toDomainList()
        }

    override fun observeFavorites(): Flow<List<Clip>> =
        combine(
            clipDao.observeFavorites(),
            retentionPreferences.retentionSettingsFlow,
        ) { entities, settings ->
            entities
                .filterExpired(settings.autoDeleteExpired, timeProvider.nowMillis())
                .toDomainList()
        }

    override fun observeTrash(): Flow<List<Clip>> =
        clipDao.observeTrash().map { it.toDomainList() }

    override fun observeByType(type: ClipType): Flow<List<Clip>> =
        combine(
            clipDao.observeByType(type),
            retentionPreferences.retentionSettingsFlow,
        ) { entities, settings ->
            entities
                .filterExpired(settings.autoDeleteExpired, timeProvider.nowMillis())
                .toDomainList()
        }

    override fun observeCounts(): Flow<ClipCounts> =
        combine(
            clipDao.observeCounts(),
            clipDao.observeActive(),
            retentionPreferences.retentionSettingsFlow,
        ) { counts, activeEntities, settings ->
            if (settings.autoDeleteExpired) {
                val now = timeProvider.nowMillis()
                val nonExpiredCount = activeEntities.count { it.expiresAt == null || it.expiresAt > now }
                counts.copy(activeCount = nonExpiredCount)
            } else {
                counts
            }
        }

    override fun search(
        query: String,
        filter: ClipFilter,
        dateFilter: DateFilter,
    ): Flow<List<Clip>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return observeEmptySearch(filter)
        }

        val ftsMatch = SearchQueryBuilder.buildFtsQuery(trimmed)
        val likePattern = SearchQueryBuilder.buildLikePattern(trimmed)
        val minTimestamp = resolveDateFilterMinMillis(dateFilter, timeProvider.nowMillis())
        val targetType = mapFilterToClipType(filter)

        return if (filter == ClipFilter.TRASH) {
            searchTrashFlow(trimmed, ftsMatch, likePattern, targetType, minTimestamp)
        } else {
            searchActiveFlow(
                trimmed,
                ftsMatch,
                likePattern,
                targetType,
                filter == ClipFilter.FAVORITES,
                filter == ClipFilter.PINNED,
                minTimestamp,
            )
        }
    }

    private fun observeEmptySearch(filter: ClipFilter): Flow<List<Clip>> =
        when (filter) {
            ClipFilter.ALL -> observeActive()
            ClipFilter.PINNED -> observePinned()
            ClipFilter.FAVORITES -> observeFavorites()
            ClipFilter.TRASH -> observeTrash()
            ClipFilter.OTP -> observeByType(ClipType.OTP)
            ClipFilter.URL -> observeByType(ClipType.URL)
            ClipFilter.PHONE -> observeByType(ClipType.PHONE)
            ClipFilter.EMAIL -> observeByType(ClipType.EMAIL)
            ClipFilter.UPI -> observeByType(ClipType.UPI)
            ClipFilter.OTHER -> observeByType(ClipType.OTHER)
        }

    private fun mapFilterToClipType(filter: ClipFilter): ClipType? =
        when (filter) {
            ClipFilter.OTP -> ClipType.OTP
            ClipFilter.URL -> ClipType.URL
            ClipFilter.PHONE -> ClipType.PHONE
            ClipFilter.EMAIL -> ClipType.EMAIL
            ClipFilter.UPI -> ClipType.UPI
            ClipFilter.OTHER -> ClipType.OTHER
            else -> null
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun searchTrashFlow(
        trimmed: String,
        ftsMatch: String?,
        likePattern: String?,
        targetType: ClipType?,
        minTimestamp: Long?,
    ): Flow<List<Clip>> {
        val ftsFlow = if (ftsMatch != null) {
            clipDao.searchTrash(ftsMatch, targetType, minTimestamp)
        } else {
            flowOf(emptyList())
        }

        return ftsFlow.flatMapLatest { ftsResults ->
            if (ftsResults.isEmpty() &&
                trimmed.length >= SearchQueryBuilder.MIN_LIKE_FALLBACK_QUERY_LENGTH &&
                likePattern != null
            ) {
                clipDao.searchLikeTrash(likePattern, targetType, minTimestamp)
            } else {
                flowOf(ftsResults)
            }
        }.map { it.toDomainList() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun searchActiveFlow(
        trimmed: String,
        ftsMatch: String?,
        likePattern: String?,
        targetType: ClipType?,
        isFavoriteOnly: Boolean,
        isPinnedOnly: Boolean,
        minTimestamp: Long?,
    ): Flow<List<Clip>> {
        val ftsFlow = if (ftsMatch != null) {
            clipDao.searchActive(ftsMatch, targetType, isFavoriteOnly, minTimestamp)
        } else {
            flowOf(emptyList())
        }

        return ftsFlow.flatMapLatest { ftsResults ->
            if (ftsResults.isEmpty() &&
                trimmed.length >= SearchQueryBuilder.MIN_LIKE_FALLBACK_QUERY_LENGTH &&
                likePattern != null
            ) {
                clipDao.searchLikeActive(likePattern, targetType, isFavoriteOnly, minTimestamp)
            } else {
                flowOf(ftsResults)
            }
        }.combine(retentionPreferences.retentionSettingsFlow) { entities, settings ->
            val filtered = if (isPinnedOnly) entities.filter { it.isPinned } else entities
            filtered
                .filterExpired(settings.autoDeleteExpired, timeProvider.nowMillis())
                .toDomainList()
        }
    }

    private fun List<ClipEntity>.filterExpired(
        autoDeleteExpired: Boolean,
        now: Long,
    ): List<ClipEntity> =
        if (autoDeleteExpired) {
            filter { it.expiresAt == null || it.expiresAt > now }
        } else {
            this
        }

    override suspend fun saveClip(
        content: String,
        source: ClipSource,
        sourcePackage: String?,
        isSensitive: Boolean?,
        options: SaveOptions?,
    ): SaveResult = withContext(ioDispatcher) {
        if (content.isBlank()) {
            return@withContext SaveResult.Ignored
        }

        val finalContent = if (content.length > ClipRepository.MAX_CONTENT_LENGTH) {
            content.take(ClipRepository.MAX_CONTENT_LENGTH)
        } else {
            content
        }

        val classification = classifier.classify(finalContent)
        val now = timeProvider.nowMillis()
        val sensitiveAndExpiry = resolveSaveAttributes(
            classification = classification,
            content = finalContent,
            source = source,
            isSensitive = isSensitive,
            options = options,
            now = now,
        ) ?: return@withContext SaveResult.Ignored

        val validFolderId = resolveValidClipsFolderId(sensitiveAndExpiry.folderId)
        val contentHash = ContentHasher.sha256Hex(ContentHasher.normalize(finalContent))

        safeDbCall {
            saveClipMutex.withLock {
                val existing = clipDao.findByHash(contentHash)
                if (existing != null) {
                    clipDao.bumpDuplicateWithOptions(
                        id = existing.id,
                        now = now,
                        forceSensitive = sensitiveAndExpiry.isSensitive,
                        targetFolderId = validFolderId,
                        expiresAt = sensitiveAndExpiry.expiresAt,
                    )
                    widgetUpdater?.triggerDebouncedUpdate()
                    SaveResult.Merged(existing.id)
                } else {
                    val entity = ClipEntity(
                        content = finalContent,
                        contentHash = contentHash,
                        type = classification.type,
                        source = source,
                        sourcePackage = sourcePackage,
                        isSensitive = sensitiveAndExpiry.isSensitive,
                        folderId = validFolderId,
                        createdAt = now,
                        updatedAt = now,
                        expiresAt = sensitiveAndExpiry.expiresAt,
                    )
                    val newId = clipDao.insert(entity)
                    widgetUpdater?.triggerDebouncedUpdate()
                    SaveResult.Created(newId)
                }
            }
        }
    }

    private data class ResolvedSaveAttributes(
        val isSensitive: Boolean,
        val expiresAt: Long?,
        val folderId: Long?,
    )

    private suspend fun resolveSaveAttributes(
        classification: ClassificationResult,
        content: String,
        source: ClipSource,
        isSensitive: Boolean?,
        options: SaveOptions?,
        now: Long,
    ): ResolvedSaveAttributes? {
        val applier = ruleApplier
        return if (options?.skipRules != true && applier != null) {
            resolveWithRuleApplier(applier, classification, content, source, isSensitive, options, now)
        } else {
            resolveWithoutRuleApplier(classification, isSensitive, options, now)
        }
    }

    private suspend fun resolveWithRuleApplier(
        applier: RuleApplier,
        classification: ClassificationResult,
        content: String,
        source: ClipSource,
        isSensitive: Boolean?,
        options: SaveOptions?,
        now: Long,
    ): ResolvedSaveAttributes? {
        val effectiveSource = options?.ruleContext?.source ?: source
        val applied = applier.evaluate(
            classification = classification,
            content = content,
            source = effectiveSource,
            isSensitiveOverride = isSensitive,
        )
        if (applied.outcome.dontSave) return null
        val computedSensitive = applied.effectiveSensitive || options?.forceSensitive == true
        val expiresAt = options?.expiresAtOverride
            ?: applied.effectiveExpireDurationMillis?.let { now + it }
        return ResolvedSaveAttributes(
            isSensitive = computedSensitive,
            expiresAt = expiresAt,
            folderId = options?.folderId ?: applied.outcome.folderId,
        )
    }

    private fun resolveWithoutRuleApplier(
        classification: ClassificationResult,
        isSensitive: Boolean?,
        options: SaveOptions?,
        now: Long,
    ): ResolvedSaveAttributes {
        val baseSensitive = isSensitive ?: (classification.sensitivity != SensitivityHint.NONE)
        val computedSensitive = baseSensitive || options?.forceSensitive == true
        val defaultExpiry = if (options?.skipRules == true) null else classification.expiresInMillis?.let { now + it }
        return ResolvedSaveAttributes(
            isSensitive = computedSensitive,
            expiresAt = options?.expiresAtOverride ?: defaultExpiry,
            folderId = options?.folderId,
        )
    }

    private suspend fun resolveValidClipsFolderId(candidateId: Long?): Long? {
        if (candidateId == null) return null
        val dao = folderDao ?: return candidateId
        val folder = safeDbCall { dao.getByIdSync(candidateId) }
        return if (folder != null && folder.scope == FolderScope.CLIPS) {
            folder.id
        } else {
            null
        }
    }

    override suspend fun setExpiry(
        ids: List<Long>,
        durationMillis: Long?,
    ): Unit = withContext(ioDispatcher) {
        if (ids.isEmpty()) return@withContext
        val expiresAt = durationMillis?.let { duration ->
            val now = timeProvider.nowMillis()
            if (duration > 0L) now + duration else now
        }
        safeDbCall {
            clipDao.setExpiresAt(ids, expiresAt)
        }
    }

    override suspend fun setPinned(id: Long, pinned: Boolean): Unit = withContext(ioDispatcher) {
        safeDbCall {
            clipDao.setPinned(id, pinned)
        }
        widgetUpdater?.triggerDebouncedUpdate()
    }

    override suspend fun setFavorite(
        id: Long,
        favorite: Boolean,
    ): Unit = withContext(ioDispatcher) {
        safeDbCall {
            clipDao.setFavorite(id, favorite)
        }
        widgetUpdater?.triggerDebouncedUpdate()
    }

    override suspend fun updateContent(
        id: Long,
        newContent: String,
    ): Unit = withContext(ioDispatcher) {
        val trimmed = newContent.trim()
        if (trimmed.isEmpty()) return@withContext
        val capped = trimmed.take(ClipRepository.MAX_CONTENT_LENGTH)
        val hash = ContentHasher.sha256Hex(capped)
        val type = classifier.classify(capped).type
        val now = timeProvider.nowMillis()
        safeDbCall {
            clipDao.updateContent(
                id = id,
                content = capped,
                contentHash = hash,
                type = type,
                updatedAt = now,
            )
        }
        widgetUpdater?.triggerDebouncedUpdate()
    }

    override suspend fun markUsed(id: Long): Unit = withContext(ioDispatcher) {
        val now = timeProvider.nowMillis()
        safeDbCall {
            clipDao.markUsed(id, now)
        }
    }

    override suspend fun moveToTrash(ids: List<Long>): Unit = withContext(ioDispatcher) {
        if (ids.isEmpty()) return@withContext
        val now = timeProvider.nowMillis()
        safeDbCall {
            clipDao.moveToTrash(ids, now)
        }
        widgetUpdater?.triggerDebouncedUpdate()
    }

    override suspend fun restore(ids: List<Long>): Unit = withContext(ioDispatcher) {
        if (ids.isEmpty()) return@withContext
        safeDbCall {
            clipDao.restore(ids)
        }
        widgetUpdater?.triggerDebouncedUpdate()
    }

    override suspend fun deletePermanently(ids: List<Long>): Unit = withContext(ioDispatcher) {
        if (ids.isEmpty()) return@withContext
        safeDbCall {
            clipDao.deletePermanently(ids)
        }
        widgetUpdater?.triggerDebouncedUpdate()
    }

    override suspend fun emptyTrash(): Unit = withContext(ioDispatcher) {
        safeDbCall {
            clipDao.emptyTrash()
        }
        widgetUpdater?.triggerDebouncedUpdate()
    }

    override suspend fun runMaintenance(
        settings: RetentionSettings?,
    ): MaintenanceResult = maintenanceMutex.withLock {
        withContext(ioDispatcher) {
            val effectiveSettings = settings ?: retentionPreferences.retentionSettingsFlow.first()
            val now = timeProvider.nowMillis()

            safeDbCall {
                // Step 1: Delete expired active clips if autoDeleteExpired is enabled
                val expiredDeleted = if (effectiveSettings.autoDeleteExpired) {
                    clipDao.deleteExpired(now)
                } else {
                    0
                }

                // Step 2: Delete trashed clips older than TrashRetention
                val trashDeleted = if (effectiveSettings.trashRetention != TrashRetention.NEVER &&
                    effectiveSettings.trashRetention.days != null
                ) {
                    val cutoff = now - (effectiveSettings.trashRetention.days.toLong() * MILLIS_PER_DAY)
                    clipDao.deleteTrashedBefore(cutoff)
                } else {
                    0
                }

                // Step 3: Move active clips older than HistoryRetention to trash
                val historyTrashed = if (effectiveSettings.historyRetention != HistoryRetention.FOREVER &&
                    effectiveSettings.historyRetention.days != null
                ) {
                    val cutoff = now - (effectiveSettings.historyRetention.days.toLong() * MILLIS_PER_DAY)
                    clipDao.moveOldActiveToTrash(cutoff, now)
                } else {
                    0
                }

                MaintenanceResult(
                    expiredDeleted = expiredDeleted,
                    trashDeleted = trashDeleted,
                    historyTrashed = historyTrashed,
                )
            }
        }
    }

    override suspend fun countOldActiveForHistoryRetention(cutoff: Long): Int = withContext(ioDispatcher) {
        safeDbCall {
            clipDao.countOldActiveForHistoryRetention(cutoff)
        }
    }

    override suspend fun getById(id: Long): Clip? = withContext(ioDispatcher) {
        safeDbCall {
            clipDao.getById(id)?.toDomain()
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private inline fun <T> safeDbCall(action: () -> T): T {
        return try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ClipRepositoryException(
                "Database operation failed: ${e.javaClass.simpleName}",
                e,
            )
        }
    }

    private companion object {
        const val MILLIS_PER_DAY: Long = 86_400_000L
    }
}

