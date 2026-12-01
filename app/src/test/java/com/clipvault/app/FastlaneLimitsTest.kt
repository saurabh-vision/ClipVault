package com.clipvault.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FastlaneLimitsTest {

    private fun findMetadataDir(): File {
        val candidates = listOf(
            File("fastlane/metadata/android"),
            File("../fastlane/metadata/android"),
            File("../../fastlane/metadata/android"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Fastlane metadata dir not found. Checked: $candidates")
    }

    @Test
    fun `metadata character lengths are within limits across all locales`() {
        val root = findMetadataDir()
        val locales = listOf("en-US", "hi-IN")

        for (loc in locales) {
            val dir = File(root, loc)
            assertTrue("Locale dir $loc should exist", dir.exists())

            val titleFile = File(dir, "title.txt")
            assertTrue("title.txt should exist for $loc", titleFile.exists())
            val titleLen = titleFile.readText().trim().length
            assertTrue("title for $loc ($titleLen chars) must be <= 30", titleLen <= 30)

            val shortFile = File(dir, "short_description.txt")
            assertTrue("short_description.txt should exist for $loc", shortFile.exists())
            val shortLen = shortFile.readText().trim().length
            assertTrue("short_description for $loc ($shortLen chars) must be <= 80", shortLen <= 80)

            val fullFile = File(dir, "full_description.txt")
            assertTrue("full_description.txt should exist for $loc", fullFile.exists())
            val fullLen = fullFile.readText().trim().length
            assertTrue("full_description for $loc ($fullLen chars) must be <= 4000", fullLen <= 4000)

            val changelogFile = File(dir, "changelogs/1000001.txt")
            assertTrue("changelog 1000001.txt should exist for $loc", changelogFile.exists())
            val chgLen = changelogFile.readText().trim().length
            assertTrue("changelog for $loc ($chgLen chars) must be <= 500", chgLen <= 500)
        }
    }
}

