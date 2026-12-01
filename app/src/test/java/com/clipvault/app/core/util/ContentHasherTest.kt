package com.clipvault.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ContentHasherTest {

    @Test
    fun normalize_trimsWhitespaceAndNormalizesLineBreaks() {
        val input = "  \t Hello World \r\n Line 2 \r Line 3 \n  "
        val expected = "Hello World \n Line 2 \n Line 3"
        assertEquals(expected, ContentHasher.normalize(input))
    }

    @Test
    fun normalize_preservesExactCase() {
        val input = "PaSsWoRd123! \r\n"
        val expected = "PaSsWoRd123!"
        assertEquals(expected, ContentHasher.normalize(input))
    }

    @Test
    fun sha256Hex_deterministicForSameInput() {
        val text = "Clipboard secret text"
        val hash1 = ContentHasher.sha256Hex(text)
        val hash2 = ContentHasher.sha256Hex(text)
        assertEquals(hash1, hash2)
        assertEquals(64, hash1.length)
    }

    @Test
    fun sha256Hex_differentCaseProducesDifferentHash() {
        val hashUpper = ContentHasher.sha256Hex("SECRET_KEY")
        val hashLower = ContentHasher.sha256Hex("secret_key")
        assertNotEquals(hashUpper, hashLower)
    }

    @Test
    fun sha256Hex_emptyStringProducesKnownSha256() {
        // Known SHA-256 for empty string is e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
        val emptyHash = ContentHasher.sha256Hex("")
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", emptyHash)
    }
}

