package com.clipvault.app.security

import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher

class FakeBiometricAuthenticator(
    var availability: BiometricAvailability = BiometricAvailability.AVAILABLE,
    var decryptResult: BiometricResult? = null,
    var encryptResult: BiometricResult? = null,
) : BiometricAuthenticator {

    override fun canAuthenticate(): BiometricAvailability = availability

    override suspend fun authenticateForDecrypt(
        activity: FragmentActivity?,
        cipher: Cipher,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ): BiometricResult = decryptResult ?: BiometricResult.Success(cipher)

    override suspend fun authenticateForEncrypt(
        activity: FragmentActivity?,
        cipher: Cipher,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ): BiometricResult = encryptResult ?: BiometricResult.Success(cipher)
}

