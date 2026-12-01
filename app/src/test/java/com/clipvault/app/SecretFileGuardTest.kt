package com.clipvault.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SecretFileGuardTest {

    private fun findProjectRoot(): File {
        val candidates = listOf(
            File("."),
            File(".."),
        )
        return candidates.firstOrNull { File(it, "settings.gradle.kts").exists() }
            ?: error("Project root not found")
    }

    @Test
    fun `gitignore contains required keystore patterns`() {
        val root = findProjectRoot()
        val gitignore = File(root, ".gitignore")
        assertTrue(".gitignore must exist", gitignore.exists())

        val text = gitignore.readText()
        assertTrue("gitignore must contain *.jks", text.contains("*.jks"))
        assertTrue("gitignore must contain *.keystore", text.contains("*.keystore"))
        assertTrue("gitignore must contain keystore.properties", text.contains("keystore.properties"))
    }

    @Test
    fun `no keystore files accidentally present in tracked directories`() {
        val root = findProjectRoot()
        val forbiddenExtensions = listOf(".jks", ".keystore", ".p12")

        root.walkTopDown()
            .filter { !it.path.contains(".gradle") && !it.path.contains("build") }
            .forEach { file ->
                val ext = "." + file.extension.lowercase()
                assertFalse("Forbidden keystore file found: ${file.path}", forbiddenExtensions.contains(ext))
            }
    }
}

