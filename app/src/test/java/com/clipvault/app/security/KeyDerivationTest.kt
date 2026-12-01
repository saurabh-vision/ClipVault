package com.clipvault.app.security

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KeyDerivationTest {

    private lateinit var keyDerivation: DefaultKeyDerivation

    @Before
    fun setUp() {
        keyDerivation = DefaultKeyDerivation()
    }

    @Test
    fun pbkdf2_deterministicOutput() {
        runTest {
        val passphrase = "correct horse battery staple".toCharArray()
        val salt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val iterations = 1000

        val key1 = keyDerivation.deriveFromPassphrase(passphrase, salt, iterations)
        val key2 = keyDerivation.deriveFromPassphrase(passphrase, salt, iterations)

        assertEquals(32, key1.size)
        assertEquals(32, key2.size)
        assertTrue(key1.constantTimeEquals(key2))

        key1.wipe()
        key2.wipe()
    }
    }

    @Test
    fun pbkdf2_differentSaltProducesDifferentKey() {
        runTest {
        val passphrase = "clipvault-master-passphrase".toCharArray()
        val salt1 = ByteArray(16) { 0x01 }
        val salt2 = ByteArray(16) { 0x02 }
        val iterations = 1000

        val key1 = keyDerivation.deriveFromPassphrase(passphrase, salt1, iterations)
        val key2 = keyDerivation.deriveFromPassphrase(passphrase, salt2, iterations)

        assertFalse(key1.constantTimeEquals(key2))

        key1.wipe()
        key2.wipe()
    }
    }

    @Test
    fun pbkdf2_differentPassphraseProducesDifferentKey() {
        runTest {
        val salt = ByteArray(16) { 0x01 }
        val iterations = 1000

        val key1 = keyDerivation.deriveFromPassphrase("passphrase-one".toCharArray(), salt, iterations)
        val key2 = keyDerivation.deriveFromPassphrase("passphrase-two".toCharArray(), salt, iterations)

        assertFalse(key1.constantTimeEquals(key2))

        key1.wipe()
        key2.wipe()
    }
    }

    @Test
    fun hkdf_domainSeparationProducesDistinctSubkeys() {
        val vmk = SecretBytes(ByteArray(32) { (it + 5).toByte() })

        val subkeyEntries = keyDerivation.deriveSubkey(
            ikm = vmk,
            salt = null,
            info = KeyDerivation.INFO_ENTRIES,
        )
        val subkeyBackup = keyDerivation.deriveSubkey(
            ikm = vmk,
            salt = null,
            info = KeyDerivation.INFO_BACKUP,
        )
        val subkeyKeyCheck = keyDerivation.deriveSubkey(
            ikm = vmk,
            salt = null,
            info = KeyDerivation.INFO_KEY_CHECK,
        )

        assertEquals(32, subkeyEntries.size)
        assertEquals(32, subkeyBackup.size)
        assertEquals(32, subkeyKeyCheck.size)

        assertFalse(subkeyEntries.constantTimeEquals(subkeyBackup))
        assertFalse(subkeyEntries.constantTimeEquals(subkeyKeyCheck))
        assertFalse(subkeyBackup.constantTimeEquals(subkeyKeyCheck))

        vmk.wipe()
        subkeyEntries.wipe()
        subkeyBackup.wipe()
        subkeyKeyCheck.wipe()
    }

    @Test
    fun hkdf_rfc5869_testCase1() {
        // RFC 5869 Test Case 1 vectors
        val ikm = SecretBytes(
            ByteArray(22) { 0x0b.toByte() },
        )
        val salt = ByteArray(13) { it.toByte() }
        val info = byteArrayOf(
            0xf0.toByte(), 0xf1.toByte(), 0xf2.toByte(), 0xf3.toByte(), 0xf4.toByte(),
            0xf5.toByte(), 0xf6.toByte(), 0xf7.toByte(), 0xf8.toByte(), 0xf9.toByte(),
        )

        // RFC 5869 OKM first 32 bytes:
        // 3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf
        val expectedOkmHex = "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"

        val derived = keyDerivation.deriveSubkey(
            ikm = ikm,
            salt = salt,
            info = info,
            outputLengthBytes = 32,
        )

        val actualHex = derived.useDirect { bytes ->
            bytes.joinToString("") { "%02x".format(it) }
        }

        assertEquals(expectedOkmHex, actualHex)

        ikm.wipe()
        derived.wipe()
    }
}

