package com.clipvault.app.features.stats

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileProviderCleanupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cleanupDirectory_deletesFilesOlderThanOneHour() {
        val shareDir = tempFolder.newFolder("share")

        val oldFile = File(shareDir, "old-card.png").apply {
            createNewFile()
            // Set last modified to 2 hours ago
            setLastModified(System.currentTimeMillis() - 7200_000L)
        }

        val freshFile = File(shareDir, "fresh-card.png").apply {
            createNewFile()
            // Set last modified to now
            setLastModified(System.currentTimeMillis())
        }

        ShareCardFileHelper.cleanupDirectory(shareDir)

        assertFalse("Old file should be deleted", oldFile.exists())
        assertTrue("Fresh file should remain", freshFile.exists())
    }
}
