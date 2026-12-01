package com.clipvault.app.security

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Static audit test enforcing secrets hygiene in [com.clipvault.app.security].
 *
 * Verifies that zero logging frameworks (Android Log, Java Util Logging, Timber, SLF4J, System.out/err)
 * are imported or invoked within the cryptographic foundation layer.
 */
class CryptoLoggingCheckTest {

    private val forbiddenPatterns = listOf(
        "android.util.Log",
        "java.util.logging",
        "System.out.print",
        "System.err.print",
        "println(",
        "print(",
        "Timber.",
        "org.slf4j",
    )

    @Test
    fun cryptoPackage_containsZeroLoggingStatements() {
        // Resolve path to security package source root
        val possibleDirs = listOf(
            File("app/src/main/java/com/clipvault/app/security"),
            File("src/main/java/com/clipvault/app/security"),
            File("../app/src/main/java/com/clipvault/app/security"),
        )

        val cryptoDir = possibleDirs.firstOrNull { it.exists() && it.isDirectory }
        assertTrue("Security package source directory not found", cryptoDir != null)

        val kotlinFiles = cryptoDir!!.listFiles { file -> file.extension == "kt" }
            ?: emptyArray()

        assertTrue("Expected Kotlin files in security directory", kotlinFiles.isNotEmpty())

        val violations = mutableListOf<String>()

        for (file in kotlinFiles) {
            val lines = file.readLines()
            lines.forEachIndexed { index, line ->
                val trimmed = line.trim()
                // Skip comments
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                    return@forEachIndexed
                }
                for (forbidden in forbiddenPatterns) {
                    if (trimmed.contains(forbidden)) {
                        violations.add("${file.name}:${index + 1} uses forbidden logging construct: '$forbidden'")
                    }
                }
            }
        }

        assertTrue(
            "Found logging statements in security package:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }
}

