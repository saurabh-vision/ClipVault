package com.clipvault.app.features.templates

import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.dao.FakeTemplateDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TemplateRepositoryTest {

    private lateinit var dao: FakeTemplateDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var repository: DefaultTemplateRepository

    @Before
    fun setUp() {
        dao = FakeTemplateDao()
        timeProvider = FakeTimeProvider()
        timeProvider.setTime(10_000L)
        repository = DefaultTemplateRepository(dao, timeProvider)
    }

    @Test
    fun createTemplate_validInput_createsSuccessfully() = runBlocking {
        val result = repository.createTemplate("Meeting Notes", "Notes: {Cursor}")
        assertTrue(result.isSuccess)
        val id = result.getOrThrow()
        assertTrue(id > 0)

        val retrieved = repository.getTemplateSync(id)
        assertNotNull(retrieved)
        assertEquals("Meeting Notes", retrieved?.title)
        assertEquals("Notes: {Cursor}", retrieved?.body)
        assertEquals(0, retrieved?.useCount)
        assertNull(retrieved?.lastUsedAt)
    }

    @Test
    fun createTemplate_blankTitleOrBody_fails() = runBlocking {
        val blankTitle = repository.createTemplate("", "Some body")
        assertTrue(blankTitle.isFailure)

        val blankBody = repository.createTemplate("Title", "   ")
        assertTrue(blankBody.isFailure)
    }

    @Test
    fun createTemplate_capAt500_failsWhenFull() = runBlocking {
        for (i in 1..DefaultTemplateRepository.MAX_TEMPLATES) {
            val res = repository.createTemplate("Template $i", "Body $i")
            assertTrue(res.isSuccess)
        }
        assertEquals(DefaultTemplateRepository.MAX_TEMPLATES, repository.getTemplateCount())

        val overCap = repository.createTemplate("Overflow", "Body")
        assertTrue(overCap.isFailure)
    }

    @Test
    fun duplicateTemplate_namesCopyOfAndResetsUsage() = runBlocking {
        val id = repository.createTemplate("Sprint Planning", "Items: {Cursor}").getOrThrow()
        repository.markUsed(id)
        val before = repository.getTemplateSync(id)
        assertEquals(1, before?.useCount)

        val dupId = repository.duplicateTemplate(id).getOrThrow()
        val duplicated = repository.getTemplateSync(dupId)
        assertNotNull(duplicated)
        assertEquals("Copy of Sprint Planning", duplicated?.title)
        assertEquals("Items: {Cursor}", duplicated?.body)
        assertEquals(0, duplicated?.useCount)
        assertNull(duplicated?.lastUsedAt)
    }

    @Test
    fun markUsed_incrementsUseCountAndSetsTimestamp() = runBlocking {
        val id = repository.createTemplate("Quick Reply", "Hello").getOrThrow()
        timeProvider.advanceTimeBy(5_000L)
        repository.markUsed(id)

        val updated = repository.getTemplateSync(id)
        assertEquals(1, updated?.useCount)
        assertEquals(15_000L, updated?.lastUsedAt)
    }

    @Test
    fun toggleFavorite_flipsState() = runBlocking {
        val id = repository.createTemplate("Template", "Body", isFavorite = false).getOrThrow()
        repository.toggleFavorite(id)
        var template = repository.getTemplateSync(id)
        assertTrue(template?.isFavorite == true)

        repository.toggleFavorite(id)
        template = repository.getTemplateSync(id)
        assertTrue(template?.isFavorite == false)
    }

    @Test
    fun insertExampleTemplates_insertsExamples() = runBlocking {
        val result = repository.insertExampleTemplates()
        assertTrue(result.isSuccess)
        assertEquals(8, result.getOrThrow())

        val list = repository.observeTemplates().first()
        assertEquals(8, list.size)
        assertTrue(list.any { it.title == "Quick Greeting" })
        assertTrue(list.any { it.title == "Meeting Follow-up" })
    }

    @Test
    fun observeTemplates_searchAndFilterFavorites() = runBlocking {
        repository.createTemplate("Alpha", "First note", isFavorite = false)
        repository.createTemplate("Beta", "Second note", isFavorite = true)

        val searchResult = repository.observeTemplates(query = "Alpha").first()
        assertEquals(1, searchResult.size)
        assertEquals("Alpha", searchResult[0].title)

        val favoritesResult = repository.observeTemplates(favoritesOnly = true).first()
        assertEquals(1, favoritesResult.size)
        assertEquals("Beta", favoritesResult[0].title)
    }
}
