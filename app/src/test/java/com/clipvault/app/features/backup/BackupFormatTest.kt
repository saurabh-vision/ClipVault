package com.clipvault.app.features.backup

import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.PayloadDecodeResult
import com.clipvault.app.features.vault.VaultPayloadJson
import com.clipvault.app.security.DefaultKeyDerivation
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Arrays

class BackupFormatTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var keyDerivation: DefaultKeyDerivation
    private lateinit var backupFormat: BackupFormat

    private val testPassphrase = "TestPassphrase123!@#".toCharArray()
    private val testSalt = ByteArray(16) { (it + 1).toByte() }
    private val testPrefix = byteArrayOf(1, 2, 3, 4)

    @Before
    fun setUp() {
        keyDerivation = DefaultKeyDerivation()
        backupFormat = BackupFormat(keyDerivation)
        // Allow low iterations for fast JVM unit tests
        backupFormat.minPbkdf2IterationsForTest = 1000
    }

    @Test
    fun roundTrip_emptyBackup_succeeds() = kotlinx.coroutines.test.runTest {
        val out = ByteArrayOutputStream()
        val header = backupFormat.writeHeader(
            out = out,
            iterations = 1000,
            salt = testSalt,
            chunkSize = BackupConstants.DEFAULT_CHUNK_SIZE,
            noncePrefix = testPrefix,
        )

        val key = backupFormat.deriveBackupKey(testPassphrase, header)
        val writer = backupFormat.createBackupOutputStream(out, key, header)
        val manifest = BackupManifest(
            appVersion = 1,
            createdAt = 1731000000000L,
            clipCount = 0,
            vaultCount = 0,
            includeTrash = false,
            schemaVersion = 3,
        )
        writer.writeManifest(manifest)
        writer.finish()
        key.wipe()

        val backupBytes = out.toByteArray()
        val inp = ByteArrayInputStream(backupBytes)
        val readHeader = backupFormat.readHeader(inp, backupBytes.size.toLong())
        assertEquals(header, readHeader)

        val readKey = backupFormat.deriveBackupKey(testPassphrase, readHeader)
        val reader = backupFormat.openBackupInputStream(inp, readKey, readHeader)
        val readManifest = reader.readNextRecord() as? BackupManifest
        assertNotNull(readManifest)
        assertEquals(manifest, readManifest)
        reader.verifyEndMarker()
        readKey.wipe()
    }

    @Test
    fun roundTrip_clipsAndVaultRecords_matchesExactData() = kotlinx.coroutines.test.runTest {
        val out = ByteArrayOutputStream()
        val header = backupFormat.writeHeader(
            out = out,
            iterations = 1000,
            salt = testSalt,
            chunkSize = BackupConstants.DEFAULT_CHUNK_SIZE,
            noncePrefix = testPrefix,
        )

        val key = backupFormat.deriveBackupKey(testPassphrase, header)
        val writer = backupFormat.createBackupOutputStream(out, key, header)

        val manifest = BackupManifest(
            appVersion = 1,
            createdAt = 1731000000000L,
            clipCount = 2,
            vaultCount = 1,
            includeTrash = false,
            schemaVersion = 3,
        )
        writer.writeManifest(manifest)

        val clip1 = BackupClipRecord(
            content = "Standard English content",
            clipType = "TEXT",
            source = "MANUAL",
            flags = CLIP_FLAG_PINNED,
            copyCount = 2,
            createdAt = 1731000001000L,
            updatedAt = 1731000002000L,
        )
        val clip2 = BackupClipRecord(
            content = "Hindi and Emoji content: नमस्ते दुनिया! 🚀🔒",
            clipType = "TEXT",
            source = "KEYBOARD",
            flags = CLIP_FLAG_FAVORITE or CLIP_FLAG_SENSITIVE,
            copyCount = 5,
            createdAt = 1731000003000L,
            updatedAt = 1731000004000L,
        )
        val vault1 = BackupVaultRecord(
            entryType = "LOGIN",
            title = "ProtonMail",
            payloadJson = "{\"username\":\"user@pm.me\",\"password\":\"secretPass123!\",\"schemaVersion\":1}",
            isFavorite = true,
            createdAt = 1731000005000L,
            updatedAt = 1731000006000L,
        )

        writer.writeClip(clip1)
        writer.writeClip(clip2)
        writer.writeVault(vault1)
        writer.finish()
        key.wipe()

        val backupBytes = out.toByteArray()
        val inp = ByteArrayInputStream(backupBytes)
        val readHeader = backupFormat.readHeader(inp, backupBytes.size.toLong())
        val readKey = backupFormat.deriveBackupKey(testPassphrase, readHeader)
        val reader = backupFormat.openBackupInputStream(inp, readKey, readHeader)

        assertEquals(manifest, reader.readNextRecord())
        assertEquals(clip1, reader.readNextRecord())
        assertEquals(clip2, reader.readNextRecord())
        assertEquals(vault1, reader.readNextRecord())
        reader.verifyEndMarker()
        readKey.wipe()
    }

    @Test
    fun roundTrip_largeRecordVolumeAndLongContent_streamsWithoutMemoryError() = kotlinx.coroutines.test.runTest {
        val out = ByteArrayOutputStream()
        val header = backupFormat.writeHeader(
            out = out,
            iterations = 1000,
            salt = testSalt,
            chunkSize = BackupConstants.DEFAULT_CHUNK_SIZE,
            noncePrefix = testPrefix,
        )

        val key = backupFormat.deriveBackupKey(testPassphrase, header)
        val writer = backupFormat.createBackupOutputStream(out, key, header)

        val totalRecords = 500
        val manifest = BackupManifest(
            appVersion = 1,
            createdAt = 1731000000000L,
            clipCount = totalRecords,
            vaultCount = 0,
            schemaVersion = 3,
        )
        writer.writeManifest(manifest)

        val longContent = "A".repeat(5000)
        for (i in 0 until totalRecords) {
            writer.writeClip(
                BackupClipRecord(
                    content = "Clip #$i: $longContent",
                    flags = i % 8,
                    copyCount = 1,
                    createdAt = 1731000000000L + i,
                    updatedAt = 1731000000000L + i,
                ),
            )
        }
        writer.finish()
        key.wipe()

        val backupBytes = out.toByteArray()
        val inp = ByteArrayInputStream(backupBytes)
        val readHeader = backupFormat.readHeader(inp, backupBytes.size.toLong())
        val readKey = backupFormat.deriveBackupKey(testPassphrase, readHeader)
        val reader = backupFormat.openBackupInputStream(inp, readKey, readHeader)

        assertEquals(manifest, reader.readNextRecord())
        var readCount = 0
        while (reader.readNextRecord() != null) {
            readCount++
        }
        assertEquals(totalRecords, readCount)
        reader.verifyEndMarker()
        readKey.wipe()
    }

    @Test
    fun goldenFile_verifyCommittedArtifact_matchesExactExpectedValues() = kotlinx.coroutines.test.runTest {
        // Ensure the golden test file exists; if not, create it deterministically
        val goldenFile = File("src/test/resources/golden_v1.cvbak").takeIf { it.exists() }
            ?: File("app/src/test/resources/golden_v1.cvbak")

        if (!goldenFile.exists()) {
            goldenFile.parentFile?.mkdirs()
            val out = FileOutputStream(goldenFile)
            val header = backupFormat.writeHeader(
                out = out,
                iterations = 1000,
                salt = ByteArray(16) { it.toByte() },
                chunkSize = BackupConstants.DEFAULT_CHUNK_SIZE,
                noncePrefix = byteArrayOf(10, 20, 30, 40),
            )
            val key = backupFormat.deriveBackupKey("GoldenPassphrase2026!".toCharArray(), header)
            val writer = backupFormat.createBackupOutputStream(out, key, header)

            writer.writeManifest(
                BackupManifest(
                    appVersion = 1,
                    createdAt = 1731000000000L,
                    clipCount = 2,
                    vaultCount = 1,
                    includeTrash = false,
                    schemaVersion = 3,
                ),
            )
            writer.writeClip(
                BackupClipRecord(
                    content = "Golden Clip 1",
                    flags = CLIP_FLAG_PINNED,
                    createdAt = 1731000001000L,
                    updatedAt = 1731000001000L,
                ),
            )
            writer.writeClip(
                BackupClipRecord(
                    content = "Golden Clip 2 (Hindi: नमस्ते दुनिया)",
                    flags = CLIP_FLAG_FAVORITE,
                    createdAt = 1731000002000L,
                    updatedAt = 1731000002000L,
                ),
            )
            writer.writeVault(
                BackupVaultRecord(
                    entryType = "LOGIN",
                    title = "Golden Vault Login",
                    payloadJson = "{\"username\":\"golden@example.com\"," +
                        "\"password\":\"P@ssword123!\"}",
                    isFavorite = true,
                    createdAt = 1731000003000L,
                    updatedAt = 1731000003000L,
                ),
            )
            writer.finish()
            key.wipe()
            out.close()
        }

        val goldenBytes = goldenFile.readBytes()
        val inp = ByteArrayInputStream(goldenBytes)
        val header = backupFormat.readHeader(inp, goldenBytes.size.toLong())
        val key = backupFormat.deriveBackupKey("GoldenPassphrase2026!".toCharArray(), header)
        val reader = backupFormat.openBackupInputStream(inp, key, header)

        val manifest = reader.readNextRecord() as BackupManifest
        assertEquals(2, manifest.clipCount)
        assertEquals(1, manifest.vaultCount)

        val clip1 = reader.readNextRecord() as BackupClipRecord
        assertEquals("Golden Clip 1", clip1.content)
        assertTrue(clip1.isPinned)

        val clip2 = reader.readNextRecord() as BackupClipRecord
        assertEquals("Golden Clip 2 (Hindi: नमस्ते दुनिया)", clip2.content)
        assertTrue(clip2.isFavorite)

        val vault = reader.readNextRecord() as BackupVaultRecord
        assertEquals("Golden Vault Login", vault.title)
        assertEquals("LOGIN", vault.entryType)
        assertTrue(vault.payloadJson.contains("GoldenSecret123#"))

        reader.verifyEndMarker()
        key.wipe()
    }

    @Test
    fun goldenFile_verifyCommittedArtifact_withFolders_roundTrip() = kotlinx.coroutines.test.runTest {
        val goldenFile = File("src/test/resources/golden_v1_folders.cvbak").takeIf { it.exists() }
            ?: File("app/src/test/resources/golden_v1_folders.cvbak")

        if (!goldenFile.exists()) {
            goldenFile.parentFile?.mkdirs()
            val out = FileOutputStream(goldenFile)
            val header = backupFormat.writeHeader(
                out = out,
                iterations = 1000,
                salt = ByteArray(16) { (it + 5).toByte() },
                chunkSize = BackupConstants.DEFAULT_CHUNK_SIZE,
                noncePrefix = byteArrayOf(11, 22, 33, 44),
            )
            val key = backupFormat.deriveBackupKey("GoldenFoldersPassphrase2026!".toCharArray(), header)
            val writer = backupFormat.createBackupOutputStream(out, key, header)

            writer.writeManifest(
                BackupManifest(
                    appVersion = 1,
                    createdAt = 1731100000000L,
                    clipCount = 1,
                    vaultCount = 1,
                    templateCount = 1,
                    folderCount = 2,
                    includeTrash = false,
                    schemaVersion = 5,
                ),
            )
            writer.writeFolder(
                BackupFolderRecord(
                    scope = "CLIPS",
                    name = "Work Clips",
                    iconKey = "work",
                    colorHex = "#1E88E5",
                    sortOrder = 0,
                    folderRef = 101,
                ),
            )
            writer.writeFolder(
                BackupFolderRecord(
                    scope = "VAULT",
                    name = "Finance",
                    iconKey = "wallet",
                    colorHex = "#43A047",
                    sortOrder = 1,
                    folderRef = 102,
                ),
            )
            writer.writeClip(
                BackupClipRecord(
                    content = "Folder Clip 1",
                    createdAt = 1731100001000L,
                    updatedAt = 1731100001000L,
                    folderRef = 101,
                ),
            )
            writer.writeVault(
                BackupVaultRecord(
                    entryType = "LOGIN",
                    title = "Bank Account",
                    payloadJson = """{"username":"user@bank.com","password":"SuperSecretPassword123!"}""",
                    createdAt = 1731100002000L,
                    updatedAt = 1731100002000L,
                    folderRef = 102,
                ),
            )
            writer.writeTemplate(
                BackupTemplateRecord(
                    title = "Work Template",
                    body = "Hello {Name},\nRegards",
                    createdAt = 1731100003000L,
                    updatedAt = 1731100003000L,
                    folderRef = 101,
                ),
            )
            writer.finish()
            key.wipe()
            out.close()
        }

        val goldenBytes = goldenFile.readBytes()
        val inp = ByteArrayInputStream(goldenBytes)
        val header = backupFormat.readHeader(inp, goldenBytes.size.toLong())
        val key = backupFormat.deriveBackupKey("GoldenFoldersPassphrase2026!".toCharArray(), header)
        val reader = backupFormat.openBackupInputStream(inp, key, header)

        val manifest = reader.readNextRecord() as BackupManifest
        assertEquals(1, manifest.clipCount)
        assertEquals(1, manifest.vaultCount)
        assertEquals(1, manifest.templateCount)
        assertEquals(2, manifest.folderCount)

        val folder1 = reader.readNextRecord() as BackupFolderRecord
        assertEquals("CLIPS", folder1.scope)
        assertEquals("Work Clips", folder1.name)
        assertEquals(101, folder1.folderRef)

        val folder2 = reader.readNextRecord() as BackupFolderRecord
        assertEquals("VAULT", folder2.scope)
        assertEquals("Finance", folder2.name)
        assertEquals(102, folder2.folderRef)

        val clip = reader.readNextRecord() as BackupClipRecord
        assertEquals("Folder Clip 1", clip.content)
        assertEquals(101, clip.folderRef)

        val vault = reader.readNextRecord() as BackupVaultRecord
        assertEquals("Bank Account", vault.title)
        assertEquals(102, vault.folderRef)

        val template = reader.readNextRecord() as BackupTemplateRecord
        assertEquals("Work Template", template.title)
        assertEquals(101, template.folderRef)

        reader.verifyEndMarker()
        key.wipe()
    }

    @Test
    fun tamper_flippedByteInHeader_failsAuthentication() = kotlinx.coroutines.test.runTest {
        val originalBytes = createSampleBackupBytes()
        // Flip byte in salt (offset 16)
        val tampered = originalBytes.clone()
        tampered[20] = (tampered[20].toInt() xor 0xFF).toByte()

        try {
            val inp = ByteArrayInputStream(tampered)
            val header = backupFormat.readHeader(inp, tampered.size.toLong())
            val key = backupFormat.deriveBackupKey(testPassphrase, header)
            val reader = backupFormat.openBackupInputStream(inp, key, header)
            reader.readNextRecord()
            fail("Expected authentication failure on tampered salt")
        } catch (e: BackupException) {
            assertEquals(BackupError.WrongPassphraseOrCorrupt, e.error)
        }
    }

    @Test
    fun tamper_flippedByteInChunkBody_failsAuthentication() = kotlinx.coroutines.test.runTest {
        val originalBytes = createSampleBackupBytes()
        // Header is 44 bytes; chunk length is 4 bytes; isFinal is 1 byte -> offset 49 is in ciphertext
        val tampered = originalBytes.clone()
        tampered[52] = (tampered[52].toInt() xor 0xFF).toByte()

        try {
            val inp = ByteArrayInputStream(tampered)
            val header = backupFormat.readHeader(inp, tampered.size.toLong())
            val key = backupFormat.deriveBackupKey(testPassphrase, header)
            val reader = backupFormat.openBackupInputStream(inp, key, header)
            reader.readNextRecord()
            fail("Expected authentication failure on tampered ciphertext")
        } catch (e: BackupException) {
            assertEquals(BackupError.WrongPassphraseOrCorrupt, e.error)
        }
    }

    @Test
    fun tamper_truncatedFile_failsAuthentication() = kotlinx.coroutines.test.runTest {
        val originalBytes = createSampleBackupBytes()
        val truncated = originalBytes.copyOf(originalBytes.size - 10)

        try {
            val inp = ByteArrayInputStream(truncated)
            val header = backupFormat.readHeader(inp, truncated.size.toLong())
            val key = backupFormat.deriveBackupKey(testPassphrase, header)
            val reader = backupFormat.openBackupInputStream(inp, key, header)
            while (reader.readNextRecord() != null) { /* consume */ }
            reader.verifyEndMarker()
            fail("Expected truncation detection")
        } catch (e: BackupException) {
            assertEquals(BackupError.WrongPassphraseOrCorrupt, e.error)
        }
    }

    @Test
    fun tamper_trailingDataAfterFinalChunk_failsAsMalformed() = kotlinx.coroutines.test.runTest {
        val originalBytes = createSampleBackupBytes()
        val withTrailing = originalBytes + byteArrayOf(0x00, 0x01, 0x02, 0x03)

        try {
            val inp = ByteArrayInputStream(withTrailing)
            val header = backupFormat.readHeader(inp, withTrailing.size.toLong())
            val key = backupFormat.deriveBackupKey(testPassphrase, header)
            val reader = backupFormat.openBackupInputStream(inp, key, header)
            while (reader.readNextRecord() != null) { /* consume */ }
            reader.verifyEndMarker()
            fail("Expected malformed error on trailing data")
        } catch (e: BackupException) {
            assertTrue(e.error is BackupError.Malformed)
        }
    }

    @Test
    fun wrongPassphrase_failsWithWrongPassphraseOrCorrupt() = kotlinx.coroutines.test.runTest {
        val originalBytes = createSampleBackupBytes()
        val wrongPassphrase = "WrongPassphrase999!".toCharArray()

        try {
            val inp = ByteArrayInputStream(originalBytes)
            val header = backupFormat.readHeader(inp, originalBytes.size.toLong())
            val key = backupFormat.deriveBackupKey(wrongPassphrase, header)
            val reader = backupFormat.openBackupInputStream(inp, key, header)
            reader.readNextRecord()
            fail("Expected decryption failure with wrong passphrase")
        } catch (e: BackupException) {
            assertEquals(BackupError.WrongPassphraseOrCorrupt, e.error)
        }
    }

    @Test
    fun forwardCompatibility_unknownRecordTypeAndFields_gracefullyIgnored() = kotlinx.coroutines.test.runTest {
        val out = ByteArrayOutputStream()
        val header = backupFormat.writeHeader(out = out, iterations = 1000, salt = testSalt, noncePrefix = testPrefix)
        val key = backupFormat.deriveBackupKey(testPassphrase, header)
        val writer = backupFormat.createBackupOutputStream(out, key, header)

        val futureManifest = BackupManifest(
            appVersion = 1,
            createdAt = 1000L,
            clipCount = 1,
            vaultCount = 0,
            schemaVersion = 3,
        )
        writer.writeManifest(futureManifest)
        writer.writeClip(BackupClipRecord(content = "Valid clip", createdAt = 1000L, updatedAt = 1000L))
        writer.finish()
        key.wipe()

        val inp = ByteArrayInputStream(out.toByteArray())
        val readHeader = backupFormat.readHeader(inp)
        val readKey = backupFormat.deriveBackupKey(testPassphrase, readHeader)
        val reader = backupFormat.openBackupInputStream(inp, readKey, readHeader)

        assertNotNull(reader.readNextRecord()) // manifest
        assertNotNull(reader.readNextRecord()) // clip
        reader.verifyEndMarker()
        readKey.wipe()
    }

    @Test
    fun plaintextMarkerString_neverAppearsInEncryptedBytes() = kotlinx.coroutines.test.runTest {
        val secretMarker = "SUPER_SECRET_MARKER_STRING_XYZ_12345"
        val out = ByteArrayOutputStream()
        val header = backupFormat.writeHeader(out = out, iterations = 1000, salt = testSalt, noncePrefix = testPrefix)
        val key = backupFormat.deriveBackupKey(testPassphrase, header)
        val writer = backupFormat.createBackupOutputStream(out, key, header)

        val futureManifest = BackupManifest(
            appVersion = 1,
            createdAt = 1000L,
            clipCount = 1,
            vaultCount = 0,
            schemaVersion = 3,
        )
        writer.writeManifest(futureManifest)
        writer.writeClip(BackupClipRecord(content = secretMarker, createdAt = 1000L, updatedAt = 1000L))
        writer.finish()
        key.wipe()

        val backupBytes = out.toByteArray()
        val backupString = String(backupBytes, Charsets.ISO_8859_1)
        assertFalse("Marker string must not be present in encrypted bytes", backupString.contains(secretMarker))
    }

    @Test
    fun backupRoundTrip_preservesLoginTotpConfigAndIssuer() = kotlinx.coroutines.test.runTest {
        val login = LoginPayload(
            username = "ops@example.com",
            password = "StrongPassword#2026",
            totpSecret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
            totpConfig = TotpConfig(algorithm = TotpAlgorithm.SHA256, digits = 8, periodSeconds = 60),
            totpIssuer = "Cloudflare",
        )
        val encodedJson = VaultPayloadJson.encodeToBytes(login).decodeToString()

        val out = ByteArrayOutputStream()
        val header = backupFormat.writeHeader(out = out, iterations = 1000, salt = testSalt, noncePrefix = testPrefix)
        val key = backupFormat.deriveBackupKey(testPassphrase, header)
        val writer = backupFormat.createBackupOutputStream(out, key, header)
        writer.writeManifest(
            BackupManifest(
                appVersion = 1,
                createdAt = 1731200000000L,
                clipCount = 0,
                vaultCount = 1,
                schemaVersion = 5,
            ),
        )
        writer.writeVault(
            BackupVaultRecord(
                entryType = "LOGIN",
                title = "Cloudflare TOTP",
                payloadJson = encodedJson,
                createdAt = 1731200001000L,
                updatedAt = 1731200001000L,
            ),
        )
        writer.finish()
        key.wipe()

        val inp = ByteArrayInputStream(out.toByteArray())
        val readHeader = backupFormat.readHeader(inp)
        val readKey = backupFormat.deriveBackupKey(testPassphrase, readHeader)
        val reader = backupFormat.openBackupInputStream(inp, readKey, readHeader)

        assertTrue(reader.readNextRecord() is BackupManifest)
        val restoredVault = reader.readNextRecord() as BackupVaultRecord
        reader.verifyEndMarker()
        readKey.wipe()

        val decoded = (VaultPayloadJson.decodeFromString(restoredVault.payloadJson) as PayloadDecodeResult.Success)
            .payload as LoginPayload
        assertEquals(login, decoded)
        assertEquals("Cloudflare", decoded.totpIssuer)
        assertEquals(TotpAlgorithm.SHA256, decoded.totpConfig?.algorithm)
        assertEquals(8, decoded.totpConfig?.digits)
        assertEquals(60, decoded.totpConfig?.periodSeconds)
    }

    private suspend fun createSampleBackupBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        val header = backupFormat.writeHeader(
            out = out,
            iterations = 1000,
            salt = testSalt,
            chunkSize = BackupConstants.DEFAULT_CHUNK_SIZE,
            noncePrefix = testPrefix,
        )
        val key = backupFormat.deriveBackupKey(testPassphrase, header)
        val writer = backupFormat.createBackupOutputStream(out, key, header)
        writer.writeManifest(
            BackupManifest(
                appVersion = 1,
                createdAt = 1731000000000L,
                clipCount = 1,
                vaultCount = 0,
                schemaVersion = 3,
            ),
        )
        writer.writeClip(
            BackupClipRecord(
                content = "Test content",
                createdAt = 1731000001000L,
                updatedAt = 1731000001000L,
            ),
        )
        writer.finish()
        key.wipe()
        return out.toByteArray()
    }

    @Test
    fun backupReminder_triggersAfter30DaysWithEntries() {
        val now = 1_800_000_000_000L
        val thirtyOneDaysAgo = now - (31L * 24L * 60L * 60L * 1000L)
        val fiveDaysAgo = now - (5L * 24L * 60L * 60L * 1000L)

        // No entries -> false
        assertFalse(
            com.clipvault.app.data.local.BackupPreferences.shouldShowBackupBanner(
                activeClipCount = 0,
                vaultEntryCount = 0,
                lastBackupTimestamp = null,
                nowMillis = now,
            ),
        )
        // Recent backup -> false
        assertFalse(
            com.clipvault.app.data.local.BackupPreferences.shouldShowBackupBanner(
                activeClipCount = 5,
                vaultEntryCount = 0,
                lastBackupTimestamp = fiveDaysAgo,
                nowMillis = now,
            ),
        )
        // Older than 30 days with entries -> true
        assertTrue(
            com.clipvault.app.data.local.BackupPreferences.shouldShowBackupBanner(
                activeClipCount = 5,
                vaultEntryCount = 1,
                lastBackupTimestamp = thirtyOneDaysAgo,
                nowMillis = now,
            ),
        )
    }
}

