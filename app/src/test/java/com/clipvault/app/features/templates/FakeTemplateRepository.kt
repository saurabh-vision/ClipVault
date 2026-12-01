package com.clipvault.app.features.templates

import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.dao.FakeTemplateDao
import kotlinx.coroutines.flow.Flow

class FakeTemplateRepository(
    private val fakeDao: FakeTemplateDao = FakeTemplateDao(),
    private val timeProvider: FakeTimeProvider = FakeTimeProvider(),
) : TemplateRepository {

    private val delegate = DefaultTemplateRepository(fakeDao, timeProvider)

    override fun observeTemplates(query: String?, favoritesOnly: Boolean): Flow<List<Template>> =
        delegate.observeTemplates(query, favoritesOnly)

    override fun observeRecentTemplates(limit: Int): Flow<List<Template>> =
        delegate.observeRecentTemplates(limit)

    override fun getTemplate(id: Long): Flow<Template?> =
        delegate.getTemplate(id)

    override suspend fun getTemplateSync(id: Long): Template? =
        delegate.getTemplateSync(id)

    override suspend fun getAllSync(): List<Template> =
        delegate.getAllSync()

    override suspend fun createTemplate(
        title: String,
        body: String,
        isFavorite: Boolean,
        folderId: Long?,
    ): Result<Long> = delegate.createTemplate(title, body, isFavorite, folderId)

    override suspend fun updateTemplate(
        id: Long,
        title: String,
        body: String,
        isFavorite: Boolean,
        folderId: Long?,
    ): Result<Unit> = delegate.updateTemplate(id, title, body, isFavorite, folderId)

    override suspend fun deleteTemplate(id: Long): Result<Unit> =
        delegate.deleteTemplate(id)

    override suspend fun duplicateTemplate(id: Long): Result<Long> =
        delegate.duplicateTemplate(id)

    override suspend fun markUsed(id: Long): Result<Unit> =
        delegate.markUsed(id)

    override suspend fun toggleFavorite(id: Long): Result<Unit> =
        delegate.toggleFavorite(id)

    override suspend fun insertExampleTemplates(): Result<Int> =
        delegate.insertExampleTemplates()

    override suspend fun getTemplateCount(): Int =
        delegate.getTemplateCount()
}

