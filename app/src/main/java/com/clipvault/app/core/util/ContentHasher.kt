package com.clipvault.app.core.util

import java.security.MessageDigest

/**
 * Utility for normalizing text and calculating deterministic SHA-256 hashes.
 */
object ContentHasher {

    /**
     * Normalizes text for consistent duplicate detection.
     * Trims leading/trailing whitespace and standardizes CRLF/CR line endings to LF (\n).
     * Case sensitivity is preserved since clipboard content often contains tokens or passwords.
     */
    fun normalize(text: String): String {
        return text.trim()
            .replace("\r\n", "\n")
            .replace("\r", "\n")
    }

    /**
     * Computes the lowercase hexadecimal representation of the SHA-256 digest of [text].
     */
    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(text.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { byte -> "%02x".format(byte) }
    }
}

