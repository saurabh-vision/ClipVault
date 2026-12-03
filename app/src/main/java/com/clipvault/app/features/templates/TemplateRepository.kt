package com.clipvault.app.features.templates

import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.dao.TemplateDao
import com.clipvault.app.data.local.entity.TemplateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository interface for managing reusable text templates.
 */
@Suppress("TooManyFunctions")
interface TemplateRepository {
    fun observeTemplates(query: String? = null, favoritesOnly: Boolean = false): Flow<List<Template>>
    fun observeRecentTemplates(limit: Int = 30): Flow<List<Template>>
    fun getTemplate(id: Long): Flow<Template?>
    suspend fun getTemplateSync(id: Long): Template?
    suspend fun getAllSync(): List<Template>
    suspend fun createTemplate(
        title: String,
        body: String,
        isFavorite: Boolean = false,
        folderId: Long? = null,
    ): Result<Long>

    suspend fun updateTemplate(
        id: Long,
        title: String,
        body: String,
        isFavorite: Boolean,
        folderId: Long? = null,
    ): Result<Unit>
    suspend fun deleteTemplate(id: Long): Result<Unit>
    suspend fun duplicateTemplate(id: Long): Result<Long>
    suspend fun markUsed(id: Long): Result<Unit>
    suspend fun toggleFavorite(id: Long): Result<Unit>
    suspend fun insertExampleTemplates(): Result<Int>
    suspend fun getTemplateCount(): Int
}

/**
 * Production implementation of [TemplateRepository].
 *
 * Enforces:
 * 1. Template capacity cap of 500 templates.
 * 2. Title length (1..100 characters, trimmed).
 * 3. Body length (1..20,000 characters).
 * 4. Safe duplication naming ("Copy of ...").
 */
@Singleton
@Suppress("TooManyFunctions")
class DefaultTemplateRepository @Inject constructor(
    private val templateDao: TemplateDao,
    private val timeProvider: TimeProvider,
) : TemplateRepository {

    companion object {
        const val MAX_TEMPLATES: Int = 500

        val DEFAULT_EXAMPLES: List<Template> = listOf(
            Template(
                title = "Quick Greeting",
                body = "Hi {Name|there},\n\nHope you're doing well! Let me know when you're free to chat.",
                isFavorite = true,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            Template(
                title = "Meeting Follow-up",
                body = "Hi {Name},\n\nThanks for the call on {Day}, {Date}. Next step: {Action Item}.\n\nBest,\n{Your Name}",
                isFavorite = false,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            Template(
                title = "Delivery Address",
                body = "Name: {Name}\nAddress: {Address}\nLandmark: {Landmark|Near main gate}\nPhone: {Phone}",
                isFavorite = false,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            Template(
                title = "Payment Reminder",
                body = "Hi {Name},\n\nFriendly reminder for {Amount} due by {Date}. Please share confirmation once done.",
                isFavorite = false,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            Template(
                title = "Leave Request",
                body = "Hi {Manager|Team},\n\nI will be on leave on {Date} due to {Reason|personal work}. " +
                    "I'll check urgent messages if needed.",
                isFavorite = false,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            Template(
                title = "Thank You & Signature",
                body = "Thank you, {Name}!\n\nRegards,\n{Your Name}\n{Role|ClipVault User}",
                isFavorite = false,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            Template(
                title = "Polite Decline",
                body = "Hi {Name},\n\nThanks for thinking of me for {Topic}. " +
                    "I won't be able to take this up right now, hope we can connect next time.",
                isFavorite = false,
                createdAt = 0L,
                updatedAt = 0L,
            ),
            Template(
                title = "नमस्ते अभिवादन (Hindi)",
                body = "नमस्ते {Name|जी},\n\nआशा है आप स्वस्थ होंगे। कृपया {Topic} के बारे में बताएं।\n\n" +
                    "धन्यवाद,\n{Your Name}",
                isFavorite = false,
                createdAt = 0L,
                updatedAt = 0L,
            ),
        )
    }

    override fun observeTemplates(
        query: String?,
        favoritesOnly: Boolean,
    ): Flow<List<Template>> {
        val baseFlow = when {
            !query.isNullOrBlank() -> templateDao.search(query.trim())
            favoritesOnly -> templateDao.observeFavorites()
            else -> templateDao.observeAll()
        }
        return baseFlow.map { list ->
            val mapped = list.map { it.toDomain() }
            if (favoritesOnly && !query.isNullOrBlank()) {
                mapped.filter { it.isFavorite }
            } else {
                mapped
            }
        }
    }

    override fun observeRecentTemplates(limit: Int): Flow<List<Template>> =
        templateDao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override fun getTemplate(id: Long): Flow<Template?> =
        templateDao.getById(id).map { it?.toDomain() }

    override suspend fun getTemplateSync(id: Long): Template? =
        templateDao.getByIdSync(id)?.toDomain()

    override suspend fun getAllSync(): List<Template> =
        templateDao.getAllSync().map { it.toDomain() }

    override suspend fun createTemplate(
        title: String,
        body: String,
        isFavorite: Boolean,
        folderId: Long?,
    ): Result<Long> {
        val trimmedTitle = title.trim()
        val validation = validateTitleAndBody(trimmedTitle, body)
        if (validation.isFailure) return Result.failure(validation.exceptionOrNull()!!)

        val count = templateDao.getCount()
        if (count >= MAX_TEMPLATES) {
            return Result.failure(IllegalStateException("Maximum limit of $MAX_TEMPLATES templates reached"))
        }

        val now = timeProvider.nowMillis()
        val entity = TemplateEntity(
            title = trimmedTitle,
            body = body,
            isFavorite = isFavorite,
            useCount = 0,
            folderId = folderId,
            createdAt = now,
            updatedAt = now,
        )
        val id = templateDao.insert(entity)
        return Result.success(id)
    }

    override suspend fun updateTemplate(
        id: Long,
        title: String,
        body: String,
        isFavorite: Boolean,
        folderId: Long?,
    ): Result<Unit> {
        val trimmedTitle = title.trim()
        val validation = validateTitleAndBody(trimmedTitle, body)
        if (validation.isFailure) return Result.failure(validation.exceptionOrNull()!!)

        val existing = templateDao.getByIdSync(id)
            ?: return Result.failure(NoSuchElementException("Template with id $id not found"))

        val now = timeProvider.nowMillis()
        val updated = existing.copy(
            title = trimmedTitle,
            body = body,
            isFavorite = isFavorite,
            folderId = folderId ?: existing.folderId,
            updatedAt = now,
        )
        templateDao.update(updated)
        return Result.success(Unit)
    }

    override suspend fun deleteTemplate(id: Long): Result<Unit> {
        templateDao.delete(id)
        return Result.success(Unit)
    }

    override suspend fun duplicateTemplate(id: Long): Result<Long> {
        val existing = templateDao.getByIdSync(id)
            ?: return Result.failure(NoSuchElementException("Template with id $id not found"))

        val count = templateDao.getCount()
        if (count >= MAX_TEMPLATES) {
            return Result.failure(IllegalStateException("Maximum limit of $MAX_TEMPLATES templates reached"))
        }

        val now = timeProvider.nowMillis()
        val duplicateTitle = generateDuplicateTitle(existing.title)
        val duplicateEntity = existing.copy(
            id = 0L,
            title = duplicateTitle,
            useCount = 0,
            lastUsedAt = null,
            createdAt = now,
            updatedAt = now,
        )
        val newId = templateDao.insert(duplicateEntity)
        return Result.success(newId)
    }

    override suspend fun markUsed(id: Long): Result<Unit> {
        val now = timeProvider.nowMillis()
        templateDao.markUsed(id, now)
        return Result.success(Unit)
    }

    override suspend fun toggleFavorite(id: Long): Result<Unit> {
        val existing = templateDao.getByIdSync(id)
            ?: return Result.failure(NoSuchElementException("Template with id $id not found"))
        val now = timeProvider.nowMillis()
        templateDao.setFavorite(id, !existing.isFavorite, now)
        return Result.success(Unit)
    }

    override suspend fun insertExampleTemplates(): Result<Int> {
        val currentCount = templateDao.getCount()
        val slotsRemaining = (MAX_TEMPLATES - currentCount).coerceAtLeast(0)
        if (slotsRemaining == 0) {
            return Result.failure(IllegalStateException("Maximum limit of $MAX_TEMPLATES templates reached"))
        }

        val now = timeProvider.nowMillis()
        val toInsert = DEFAULT_EXAMPLES.take(slotsRemaining).map { example ->
            example.toEntity().copy(
                createdAt = now,
                updatedAt = now,
            )
        }
        val ids = templateDao.insertAll(toInsert)
        return Result.success(ids.size)
    }

    override suspend fun getTemplateCount(): Int = templateDao.getCount()

    private fun validateTitleAndBody(title: String, body: String): Result<Unit> {
        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("Title cannot be blank"))
        }
        if (title.length > TemplateEngine.MAX_TITLE_LENGTH) {
            return Result.failure(
                IllegalArgumentException("Title exceeds maximum of ${TemplateEngine.MAX_TITLE_LENGTH} characters"),
            )
        }
        if (body.isBlank()) {
            return Result.failure(IllegalArgumentException("Template body cannot be blank"))
        }
        if (body.length > TemplateEngine.MAX_BODY_LENGTH) {
            return Result.failure(
                IllegalArgumentException("Body exceeds maximum of ${TemplateEngine.MAX_BODY_LENGTH} characters"),
            )
        }
        return Result.success(Unit)
    }

    private fun generateDuplicateTitle(originalTitle: String): String {
        val prefix = "Copy of "
        val base = if (originalTitle.startsWith(prefix)) originalTitle else "$prefix$originalTitle"
        return if (base.length > TemplateEngine.MAX_TITLE_LENGTH) {
            base.take(TemplateEngine.MAX_TITLE_LENGTH)
        } else {
            base
        }
    }
}
