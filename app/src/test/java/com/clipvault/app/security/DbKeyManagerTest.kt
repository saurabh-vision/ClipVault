package com.clipvault.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream

class DbKeyManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeKeystore: FakeKeystoreProvider
    private lateinit var dbKeyManager: DbKeyManager

    @Before
    fun setUp() {
        fakeKeystore = FakeKeystoreProvider()
        dbKeyManager = DbKeyManager(
            storageDir = tempFolder.root,
            keystoreProvider = fakeKeystore,
        )
    }

    @Test
    fun getOrCreateDbKey_createsAndPersistsKeyOnFirstRun() {
        val result = dbKeyManager.getOrCreateDbKey()
        assertTrue(result is CryptoResult.Success)
        val key = (result as CryptoResult.Success).data

        assertEquals(32, key.size)
        assertTrue(fakeKeystore.hasKey(KeystoreProvider.DB_WRAP_KEY_ALIAS))

        val keyFile = File(tempFolder.root, DbKeyManager.DB_KEY_FILE_NAME)
        assertTrue(keyFile.exists())
        assertTrue(keyFile.length() >= CryptoEnvelope.MIN_ENVELOPE_LENGTH)

        key.wipe()
    }

    @Test
    fun getOrCreateDbKey_returnsIdenticalKeyOnSubsequentInvocations() {
        val result1 = dbKeyManager.getOrCreateDbKey()
        assertTrue(result1 is CryptoResult.Success)
        val key1 = (result1 as CryptoResult.Success).data

        // Instantiate new manager instance over same directory
        val manager2 = DbKeyManager(
            storageDir = tempFolder.root,
            keystoreProvider = fakeKeystore,
        )
        val result2 = manager2.getOrCreateDbKey()
        assertTrue(result2 is CryptoResult.Success)
        val key2 = (result2 as CryptoResult.Success).data

        assertTrue(key1.constantTimeEquals(key2))

        key1.wipe()
        key2.wipe()
    }

    @Test
    fun getOrCreateDbKey_corruptedFileFailsClosedWithoutOverwrite() {
        // Create initial key
        val result1 = dbKeyManager.getOrCreateDbKey()
        assertTrue(result1 is CryptoResult.Success)
        (result1 as CryptoResult.Success).data.wipe()

        // Corrupt file contents
        val keyFile = File(tempFolder.root, DbKeyManager.DB_KEY_FILE_NAME)
        val corruptedBytes = byteArrayOf(0, 1, 2, 3)
        FileOutputStream(keyFile).use { it.write(corruptedBytes) }

        // Attempt retrieval: should fail closed and not overwrite corrupted file
        val resultCorrupt = dbKeyManager.getOrCreateDbKey()
        assertTrue(resultCorrupt is CryptoResult.Failure)
        assertEquals(CryptoError.MALFORMED, (resultCorrupt as CryptoResult.Failure).error)

        // Verify corrupted file was not overwritten with a new key
        val currentBytes = keyFile.readBytes()
        assertTrue(corruptedBytes.contentEquals(currentBytes))
    }

    @Test
    fun resetDbKey_deletesFileAndKeystoreKey() {
        val result = dbKeyManager.getOrCreateDbKey()
        assertTrue(result is CryptoResult.Success)
        (result as CryptoResult.Success).data.wipe()

        val resetResult = dbKeyManager.resetDbKey()
        assertTrue(resetResult is CryptoResult.Success)

        val keyFile = File(tempFolder.root, DbKeyManager.DB_KEY_FILE_NAME)
        assertFalse(keyFile.exists())
        assertFalse(fakeKeystore.hasKey(KeystoreProvider.DB_WRAP_KEY_ALIAS))
    }
}

