package com.clipvault.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

class ChangelogExtractionTest {

    private fun findChangelog(): File {
        val candidates = listOf(
            File("CHANGELOG.md"),
            File("../CHANGELOG.md"),
            File("../../CHANGELOG.md"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("CHANGELOG.md not found. Checked: $candidates")
    }

    private fun extractNotes(version: String, content: String): String? {
        val regex = "## \\[" + Pattern.quote(version) + "\\][^\n]*\n(.*?)(?=\n## \\[|\\Z)"
        val pattern = Pattern.compile(regex, Pattern.DOTALL)
        val matcher = pattern.matcher(content)
        return if (matcher.find()) {
            matcher.group(1)?.trim()
        } else {
            null
        }
    }

    @Test
    fun `extracts release notes for 1_0_0_rc1`() {
        val changelog = findChangelog()
        val text = changelog.readText()

        val notes = extractNotes("1.0.0-rc.1", text)
        assertNotNull("Should extract notes for 1.0.0-rc.1", notes)
        assertTrue("Notes should mention Offline or Features", notes!!.contains("Offline") || notes.contains("Added"))
        assertFalse("Notes should not be empty", notes.isBlank())
    }

    @Test
    fun `returns null for non-existent version`() {
        val changelog = findChangelog()
        val text = changelog.readText()

        val notes = extractNotes("9.9.9-never", text)
        assertTrue("Should return null for non-existent version", notes == null)
    }
}

