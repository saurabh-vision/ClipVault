package com.clipvault.app.features.templates

import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.dao.FakeTemplateDao
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TemplateTransferTest {

    private lateinit var dao: FakeTemplateDao
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var repository: DefaultTemplateRepository

    @Before
    fun setUp() {
        dao = FakeTemplateDao()
        timeProvider = FakeTimeProvider()
        repository = DefaultTemplateRepository(dao, timeProvider)
    }

    @Test
    fun exportToJson_validTemplates_producesExpectedFormat() {
        val templates = listOf(
            Template(
                id = 1L,
                title = "Email Signoff",
                body = "Best regards,\n{Your Name}",
                isFavorite = true,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        val json = TemplateTransfer.exportToJson(templates, exportedAt = 2000L)
        assertTrue(json.contains("\"format\": \"clipvault-templates\""))
        assertTrue(json.contains("\"version\": 1"))
        assertTrue(json.contains("\"title\": \"Email Signoff\""))
        val reloaded = TemplateTransfer.parseImport(json).getOrThrow()
        assertEquals(1, reloaded.templates.size)
        assertEquals("Email Signoff", reloaded.templates[0].title)
    }

    @Test
    fun parseImport_validJson_parsesCorrectly() {
        val json = """
            {
                "format": "clipvault-templates",
                "version": 1,
                "exportedAt": 1000,
                "templates": [
                    {
                        "title": "Quick Reply",
                        "body": "Hi {Name}!",
                        "isFavorite": true
                    }
                ]
            }
        """.trimIndent()

        val parsedResult = TemplateTransfer.parseImport(json)
        assertTrue(parsedResult.isSuccess)
        val parsed = parsedResult.getOrThrow()
        assertEquals(1, parsed.templates.size)
        assertEquals("Quick Reply", parsed.templates[0].title)
        assertEquals("Hi {Name}!", parsed.templates[0].body)
        assertTrue(parsed.templates[0].isFavorite)
    }

    @Test
    fun parseImport_invalidFormatOrVersion_fails() {
        val wrongFormat = """
            {
                "format": "other-app",
                "version": 1,
                "exportedAt": 1000,
                "templates": []
            }
        """.trimIndent()
        assertTrue(TemplateTransfer.parseImport(wrongFormat).isFailure)

        val wrongVersion = """
            {
                "format": "clipvault-templates",
                "version": 99,
                "exportedAt": 1000,
                "templates": []
            }
        """.trimIndent()
        assertTrue(TemplateTransfer.parseImport(wrongVersion).isFailure)
    }

    @Test
    fun previewAndApplyImport_handlesConflictsAccordingToResolution() = runBlocking {
        repository.createTemplate("Meeting Notes", "Original notes body")
        val existing = repository.getAllSync()

        val file = TemplateTransfer.TemplateTransferFile(
            exportedAt = 1000L,
            templates = listOf(
                TemplateTransfer.TemplateTransferItem("Meeting Notes", "New meeting notes", isFavorite = true),
                TemplateTransfer.TemplateTransferItem("New Template", "Brand new template body", isFavorite = false),
            ),
        )

        val preview = TemplateTransfer.previewImport(file, existing)
        assertEquals(2, preview.totalInFile)
        assertEquals(1, preview.duplicatesCount)
        assertEquals(2, preview.candidates.size)

        // 1. Test OVERWRITE
        val overwriteResult = TemplateTransfer.applyImport(
            preview.candidates,
            TemplateTransfer.ConflictResolution.OVERWRITE,
            repository,
        ).getOrThrow()
        assertEquals(1, overwriteResult.importedCount)
        assertEquals(1, overwriteResult.overwrittenCount)

        val overwritten = repository.getAllSync().first { it.title == "Meeting Notes" }
        assertEquals("New meeting notes", overwritten.body)

        // 2. Test RENAME
        val renameResult = TemplateTransfer.applyImport(
            preview.candidates,
            TemplateTransfer.ConflictResolution.RENAME,
            repository,
        ).getOrThrow()
        assertEquals(1, renameResult.renamedCount)

        val allTemplates = repository.getAllSync()
        assertTrue(allTemplates.any { it.title == "Meeting Notes (1)" })
    }
}
