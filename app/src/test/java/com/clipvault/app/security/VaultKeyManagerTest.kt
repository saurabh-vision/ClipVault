package com.clipvault.app.security

import com.clipvault.app.core.util.FakeTimeProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom

class VaultKeyManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeKeystore: FakeKeystoreProvider
    private lateinit var aesGcmCipher: JcaAesGcmCipher
    private lateinit var keyDerivation: DefaultKeyDerivation
    private lateinit var timeProvider: FakeTimeProvider
    private lateinit var attemptLimiter: PassphraseAttemptLimiter
    private lateinit var vaultKeyManager: VaultKeyManager

    private val masterPassphrase = "Correct-Horse-Battery-Staple-99!".toCharArray()
    private val testIterations = 1000 // Fast iterations for unit tests

    @Before
    fun setUp() {
        val secureRandom = SecureRandom()
        fakeKeystore = FakeKeystoreProvider()
        aesGcmCipher = JcaAesGcmCipher(secureRandom)
        keyDerivation = DefaultKeyDerivation()
        timeProvider = FakeTimeProvider(currentTimeMillis = 1_000_000L)
        attemptLimiter = PassphraseAttemptLimiter(storageDir = tempFolder.root, timeProvider = timeProvider)

        vaultKeyManager = VaultKeyManager(
            storageDir = tempFolder.root,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = aesGcmCipher,
            keyDerivation = keyDerivation,
            attemptLimiter = attemptLimiter,
            secureRandom = secureRandom,
        )
    }

    @Test
    fun isVaultSetUp_initiallyFalse_trueAfterCreation() {
        runTest {
        assertFalse(vaultKeyManager.isVaultSetUp())

        val createResult = vaultKeyManager.createVault(
            passphrase = masterPassphrase,
            pbkdf2Iterations = testIterations,
        )
        assertTrue(createResult is CryptoResult.Success)
        assertTrue(vaultKeyManager.isVaultSetUp())
    }
    }

    @Test
    fun createVault_weakPassphrase_rejected() {
        runTest {
        val weak = "short".toCharArray()
        val result = vaultKeyManager.createVault(weak, pbkdf2Iterations = testIterations)

        assertTrue(result is CryptoResult.Failure)
        assertEquals(CryptoError.WEAK_PASSPHRASE, (result as CryptoResult.Failure).error)
        assertFalse(vaultKeyManager.isVaultSetUp())
    }
    }

    @Test
    fun createVault_alreadyExists_failsWithoutOverwrite() {
        runTest {
        val createResult1 = vaultKeyManager.createVault(
            passphrase = masterPassphrase,
            pbkdf2Iterations = testIterations,
        )
        assertTrue(createResult1 is CryptoResult.Success)

        // Second creation attempt must fail closed
        val createResult2 = vaultKeyManager.createVault(
            passphrase = "Another-Valid-Passphrase-123!".toCharArray(),
            pbkdf2Iterations = testIterations,
        )
        assertTrue(createResult2 is CryptoResult.Failure)
        assertEquals(CryptoError.MALFORMED, (createResult2 as CryptoResult.Failure).error)
    }
    }

    @Test
    fun unlockWithPassphrase_successAndItemEncryptionRoundTrip() {
        runTest {
        vaultKeyManager.createVault(
            passphrase = masterPassphrase,
            pbkdf2Iterations = testIterations,
        )

        val unlockResult = vaultKeyManager.unlockWithPassphrase(masterPassphrase)
        assertTrue(unlockResult is CryptoResult.Success)
        val session = (unlockResult as CryptoResult.Success).data
        assertFalse(session.isLocked)

        val plaintext = "Vault confidential note payload".toByteArray(Charsets.UTF_8)
        val encryptResult = session.encryptItem(plaintext)
        assertTrue(encryptResult is CryptoResult.Success)
        val envelope = (encryptResult as CryptoResult.Success).data

        val decryptResult = session.decryptItem(envelope)
        assertTrue(decryptResult is CryptoResult.Success)
        assertArrayEquals(plaintext, (decryptResult as CryptoResult.Success).data)

        // Session lock wipes VMK
        session.lock()
        assertTrue(session.isLocked)

        val encryptAfterLock = session.encryptItem(plaintext)
        assertTrue(encryptAfterLock is CryptoResult.Failure)
        assertEquals(CryptoError.AUTH_REQUIRED, (encryptAfterLock as CryptoResult.Failure).error)
    }
    }

    @Test
    fun unlockWithPassphrase_wrongPassphrase_triggersLimiter() {
        runTest {
        vaultKeyManager.createVault(
            passphrase = masterPassphrase,
            pbkdf2Iterations = testIterations,
        )

        val wrongPass = "Wrong-Passphrase-123!".toCharArray()

        // 3 failures
        repeat(3) {
            val failResult = vaultKeyManager.unlockWithPassphrase(wrongPass)
            assertTrue(failResult is CryptoResult.Failure)
            assertEquals(CryptoError.WRONG_KEY_OR_TAMPERED, (failResult as CryptoResult.Failure).error)
        }

        // 4th attempt is throttled
        val throttledResult = vaultKeyManager.unlockWithPassphrase(wrongPass)
        assertTrue(throttledResult is CryptoResult.Failure)
        assertEquals(CryptoError.THROTTLED, (throttledResult as CryptoResult.Failure).error)

        // Even correct passphrase is blocked while throttled
        val correctWhileThrottled = vaultKeyManager.unlockWithPassphrase(masterPassphrase)
        assertTrue(correctWhileThrottled is CryptoResult.Failure)
        assertEquals(CryptoError.THROTTLED, (correctWhileThrottled as CryptoResult.Failure).error)

        // Advance past cooldown (5 seconds)
        timeProvider.advanceTimeBy(5_001L)

        // Now correct passphrase unlocks and clears limiter
        val unlockSuccess = vaultKeyManager.unlockWithPassphrase(masterPassphrase)
        assertTrue(unlockSuccess is CryptoResult.Success)
        (unlockSuccess as CryptoResult.Success).data.lock()
        assertFalse(attemptLimiter.isThrottled())
    }
    }

    @Test
    fun verifyPassphrase_checksCorrectnessWithoutLeavingSessionOpen() {
        runTest {
        vaultKeyManager.createVault(
            passphrase = masterPassphrase,
            pbkdf2Iterations = testIterations,
        )

        val verifyCorrect = vaultKeyManager.verifyPassphrase(masterPassphrase)
        assertTrue(verifyCorrect is CryptoResult.Success)
        assertTrue((verifyCorrect as CryptoResult.Success).data)

        val verifyWrong = vaultKeyManager.verifyPassphrase("Wrong-Passphrase-123!".toCharArray())
        assertTrue(verifyWrong is CryptoResult.Success)
        assertFalse((verifyWrong as CryptoResult.Success).data)
    }
    }

    @Test
    fun changePassphrase_preservesItemDecryptability() {
        runTest {
        val oldPass = masterPassphrase
        val newPass = "Brand-New-Master-Passphrase-42!".toCharArray()

        vaultKeyManager.createVault(
            passphrase = oldPass,
            pbkdf2Iterations = testIterations,
        )

        // Unlock with old passphrase and encrypt an item
        val session1 = (vaultKeyManager.unlockWithPassphrase(oldPass) as CryptoResult.Success).data
        val plaintext = "Data encrypted under initial passphrase".toByteArray(Charsets.UTF_8)
        val envelope = (session1.encryptItem(plaintext) as CryptoResult.Success).data
        session1.lock()

        // Change passphrase
        val changeResult = vaultKeyManager.changePassphrase(
            oldPassphrase = oldPass,
            newPassphrase = newPass,
            newIterations = testIterations,
        )
        assertTrue(changeResult is CryptoResult.Success)

        // Old passphrase should no longer work
        val oldUnlock = vaultKeyManager.unlockWithPassphrase(oldPass)
        assertTrue(oldUnlock is CryptoResult.Failure)
        assertEquals(CryptoError.WRONG_KEY_OR_TAMPERED, (oldUnlock as CryptoResult.Failure).error)

        // New passphrase unlocks and decrypts the previously saved item
        val session2 = (vaultKeyManager.unlockWithPassphrase(newPass) as CryptoResult.Success).data
        val decryptResult = session2.decryptItem(envelope)
        assertTrue(decryptResult is CryptoResult.Success)
        assertArrayEquals(plaintext, (decryptResult as CryptoResult.Success).data)
        session2.lock()
    }
    }

    @Test
    fun biometricUnlock_enableAndDisable() {
        runTest {
        vaultKeyManager.createVault(
            passphrase = masterPassphrase,
            pbkdf2Iterations = testIterations,
        )

        val session = (vaultKeyManager.unlockWithPassphrase(masterPassphrase) as CryptoResult.Success).data

        // Ensure key in fake keystore
        fakeKeystore.ensureKey(KeystoreProvider.VAULT_WRAP_KEY_ALIAS, KeystoreKeySpec.VaultWrapSpec)
        val encryptResult = fakeKeystore.initAuthEncryptCipher(KeystoreProvider.VAULT_WRAP_KEY_ALIAS)
        val encryptCipher = (encryptResult as CryptoResult.Success).data

        // Enable biometric unlock
        val enableResult = vaultKeyManager.enableBiometricUnlock(session, encryptCipher)
        assertTrue(enableResult is CryptoResult.Success)
        session.lock()

        // Read vault key file to get IV for decryption cipher
        val keyFile = File(tempFolder.root, VaultKeyManager.VAULT_KEY_FILE_NAME)
        val fileData = (VaultKeyFile.readFromFile(keyFile) as CryptoResult.Success).data
        val keystoreEnvelope = fileData.keystoreWrappedVmk!!

        // Unlock via Keystore cipher
        val decryptResult = fakeKeystore.initAuthDecryptCipher(
            KeystoreProvider.VAULT_WRAP_KEY_ALIAS,
            keystoreEnvelope.iv,
        )
        val decryptCipher = (decryptResult as CryptoResult.Success).data
        val keystoreUnlock = vaultKeyManager.unlockWithKeystore(decryptCipher)
        assertTrue(keystoreUnlock is CryptoResult.Success)
        val keystoreSession = (keystoreUnlock as CryptoResult.Success).data
        assertFalse(keystoreSession.isLocked)
        keystoreSession.lock()

        // Disable biometric unlock
        val disableResult = vaultKeyManager.disableBiometricUnlock()
        assertTrue(disableResult is CryptoResult.Success)

        val updatedFile = (VaultKeyFile.readFromFile(keyFile) as CryptoResult.Success).data
        assertEquals(null, updatedFile.keystoreWrappedVmk)
        assertFalse(fakeKeystore.hasKey(KeystoreProvider.VAULT_WRAP_KEY_ALIAS))
    }
    }

    @Test
    fun atomicWriteRecovery_recoversFromBackupFile() {
        runTest {
        vaultKeyManager.createVault(
            passphrase = masterPassphrase,
            pbkdf2Iterations = testIterations,
        )

        val keyFile = File(tempFolder.root, VaultKeyManager.VAULT_KEY_FILE_NAME)
        val backupFile = File(tempFolder.root, "${VaultKeyManager.VAULT_KEY_FILE_NAME}.bak")

        // Simulate crash right after backup: copy keyFile to backupFile and delete keyFile
        keyFile.copyTo(backupFile, overwrite = true)
        keyFile.delete()

        assertTrue(vaultKeyManager.isVaultSetUp())

        // Unlock should recover from .bak file
        val unlockResult = vaultKeyManager.unlockWithPassphrase(masterPassphrase)
        assertTrue(unlockResult is CryptoResult.Success)
        (unlockResult as CryptoResult.Success).data.lock()
    }
    }

    @Test
    fun changePassphrase_failureOrWeakNew_keepsOldPassphraseValid() {
        runTest {
            vaultKeyManager.createVault(
                passphrase = masterPassphrase,
                pbkdf2Iterations = testIterations,
            )

            // Attempt with wrong old passphrase
            val wrongOld = vaultKeyManager.changePassphrase(
                oldPassphrase = "wrong-old-passphrase".toCharArray(),
                newPassphrase = "Another!Strong#Passphrase99".toCharArray(),
                newIterations = testIterations,
            )
            assertTrue(wrongOld is CryptoResult.Failure)

            // Attempt with weak new passphrase
            val weakNew = vaultKeyManager.changePassphrase(
                oldPassphrase = masterPassphrase,
                newPassphrase = "123".toCharArray(),
                newIterations = testIterations,
            )
            assertTrue(weakNew is CryptoResult.Failure)

            // Original master passphrase still unlocks cleanly
            val unlock = vaultKeyManager.unlockWithPassphrase(masterPassphrase)
            assertTrue(unlock is CryptoResult.Success)
            (unlock as CryptoResult.Success).data.lock()
        }
    }
}

