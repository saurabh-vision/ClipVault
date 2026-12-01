package com.clipvault.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretBytesTest {

    @Test
    fun wipe_fillsWithZerosAndMarksWiped() {
        val original = byteArrayOf(1, 2, 3, 4, 5)
        val secret = SecretBytes.wrapAndWipeSource(original)

        assertFalse(secret.isWiped)
        assertEquals(5, secret.size)

        secret.wipe()
        assertTrue(secret.isWiped)
    }

    @Test
    fun close_automaticallyWipes() {
        val original = byteArrayOf(10, 20, 30)
        val secret = SecretBytes.wrapAndWipeSource(original)

        secret.use {
            assertFalse(it.isWiped)
        }
        assertTrue(secret.isWiped)
    }

    @Test
    fun wrapAndWipeSource_zeroesInputSourceImmediately() {
        val source = byteArrayOf(7, 8, 9)
        val secret = SecretBytes.wrapAndWipeSource(source)

        assertTrue(source.all { it == 0.toByte() })
        assertFalse(secret.isWiped)
        assertEquals(3, secret.size)
        secret.wipe()
    }

    @Test
    fun toString_doesNotLeakRawBytes() {
        val secret = SecretBytes(byteArrayOf(1, 2, 3))
        val str = secret.toString()
        assertTrue(str.startsWith("SecretBytes(size="))
        assertFalse(str.contains("1, 2, 3"))
        assertFalse(str.contains("[B@"))
        secret.wipe()
    }

    @Test
    fun constantTimeEquals_comparesCorrectly() {
        val a = SecretBytes(byteArrayOf(1, 2, 3))
        val b = SecretBytes(byteArrayOf(1, 2, 3))
        val c = SecretBytes(byteArrayOf(1, 2, 4))
        val d = SecretBytes(byteArrayOf(1, 2))

        assertTrue(a.constantTimeEquals(b))
        assertFalse(a.constantTimeEquals(c))
        assertFalse(a.constantTimeEquals(d))

        a.wipe()
        b.wipe()
        c.wipe()
        d.wipe()
    }

    @Test
    fun charArrayWipe_clearsAllChars() {
        val chars = charArrayOf('s', 'e', 'c', 'r', 'e', 't')
        chars.wipe()
        assertTrue(chars.all { it == '\u0000' })
    }
}

