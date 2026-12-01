package com.clipvault.app.security

import android.content.Context
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Status of biometric hardware and enrollment on the host device.
 */
enum class BiometricAvailability {
    /**
     * Biometric hardware is present, functional, and has enrolled credentials.
     */
    AVAILABLE,

    /**
     * Hardware is present, but no biometric credentials (fingerprints/face) are enrolled.
     */
    NONE_ENROLLED,

    /**
     * No biometric hardware exists on this device.
     */
    NO_HARDWARE,

    /**
     * Biometric sensors are temporarily unavailable or busy.
     */
    UNAVAILABLE,

    /**
     * Biometric authentication is unsupported by the OS or security policies.
     */
    UNSUPPORTED,
}

/**
 * Result of a biometric authentication attempt.
 */
sealed interface BiometricResult {
    /**
     * Authentication succeeded and returned the authorized [Cipher] bound to the hardware Keystore.
     */
    data class Success(val authenticatedCipher: Cipher) : BiometricResult

    /**
     * User dismissed the prompt via the back gesture or tapping outside.
     */
    data object Cancelled : BiometricResult

    /**
     * User explicitly selected the negative button fallback (e.g., "Use passphrase").
     */
    data object UserFallback : BiometricResult

    /**
     * Biometric attempts are locked out due to repeated failures.
     */
    data class Lockout(val isPermanent: Boolean) : BiometricResult

    /**
     * The underlying AndroidKeyStore biometric key was invalidated by a new biometric enrollment
     * or security change. User must unlock with their master passphrase to re-bind.
     */
    data object KeyInvalidated : BiometricResult

    /**
     * Authentication failed with an unrecoverable system error code.
     */
    data class Error(val errorCode: Int, val errorMessage: String) : BiometricResult
}

/**
 * Contract abstracting platform [androidx.biometric.BiometricPrompt] operations.
 *
 * Enables deterministic testing on JVM with fake implementations.
 */
interface BiometricAuthenticator {

    /**
     * Inspects device biometric capabilities for [androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG].
     */
    fun canAuthenticate(): BiometricAvailability

    /**
     * Prompts the user for biometric authorization with a decryption [cipher] in [Cipher.DECRYPT_MODE].
     */
    suspend fun authenticateForDecrypt(
        activity: FragmentActivity?,
        cipher: Cipher,
        title: String,
        subtitle: String? = null,
        negativeButtonText: String,
    ): BiometricResult

    /**
     * Prompts the user for biometric authorization with an encryption [cipher] in [Cipher.ENCRYPT_MODE].
     */
    suspend fun authenticateForEncrypt(
        activity: FragmentActivity?,
        cipher: Cipher,
        title: String,
        subtitle: String? = null,
        negativeButtonText: String,
    ): BiometricResult
}

/**
 * Production implementation of [BiometricAuthenticator] wrapping [androidx.biometric.BiometricPrompt].
 *
 * Architectural & Compatibility Notes:
 * 1. API 26–29 vs 30+ Compatibility: On Android 9–10 (API 28–29), passing both [BiometricManager.Authenticators.BIOMETRIC_STRONG]
 *    and [BiometricManager.Authenticators.DEVICE_CREDENTIAL] to PromptInfo with a [BiometricPrompt.CryptoObject] throws
 *    an [IllegalArgumentException]. ClipVault strictly sets [BiometricManager.Authenticators.BIOMETRIC_STRONG] across
 *    all versions and configures an explicit negative button ("Use passphrase") for credential fallback.
 * 2. Key Invalidation: Detects [KeyPermanentlyInvalidatedException] when initializing or presenting the [BiometricPrompt.CryptoObject],
 *    routing to [BiometricResult.KeyInvalidated] so the UI can instruct the user to re-enable biometric unlock.
 * 3. Secrets Hygiene: No passphrases, keys, or biometric payloads are logged.
 */
@Singleton
class DefaultBiometricAuthenticator @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : BiometricAuthenticator {

    override fun canAuthenticate(): BiometricAvailability {
        val manager = BiometricManager.from(context)
        return when (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.UNAVAILABLE
            else -> BiometricAvailability.UNSUPPORTED
        }
    }

    override suspend fun authenticateForDecrypt(
        activity: FragmentActivity?,
        cipher: Cipher,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ): BiometricResult = authenticateInternal(activity, cipher, title, subtitle, negativeButtonText)

    override suspend fun authenticateForEncrypt(
        activity: FragmentActivity?,
        cipher: Cipher,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ): BiometricResult = authenticateInternal(activity, cipher, title, subtitle, negativeButtonText)

    @Suppress("TooGenericExceptionCaught")
    private suspend fun authenticateInternal(
        activity: FragmentActivity?,
        cipher: Cipher,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ): BiometricResult = withContext(Dispatchers.Main.immediate) {
        if (activity == null) {
            return@withContext BiometricResult.Error(-1, "Activity is null")
        }
        suspendCancellableCoroutine<BiometricResult> { continuation ->
            val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(negativeButtonText)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)

            if (subtitle != null) {
                promptInfoBuilder.setSubtitle(subtitle)
            }

            val executor = ContextCompat.getMainExecutor(activity)
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authenticatedCipher = result.cryptoObject?.cipher
                    if (authenticatedCipher != null) {
                        continuation.resume(BiometricResult.Success(authenticatedCipher))
                    } else {
                        continuation.resume(
                            BiometricResult.Error(
                                errorCode = -1,
                                errorMessage = "Authenticated cipher unavailable in CryptoObject",
                            ),
                        )
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val result = when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> BiometricResult.UserFallback
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> BiometricResult.Cancelled
                        BiometricPrompt.ERROR_LOCKOUT -> BiometricResult.Lockout(isPermanent = false)
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> BiometricResult.Lockout(isPermanent = true)
                        else -> BiometricResult.Error(errorCode, errString.toString())
                    }
                    continuation.resume(result)
                }
            }

            val prompt = BiometricPrompt(activity, executor, callback)

            continuation.invokeOnCancellation {
                try {
                    prompt.cancelAuthentication()
                } catch (_: Exception) {
                    // Ignore cancellation race conditions
                }
            }

            try {
                prompt.authenticate(
                    promptInfoBuilder.build(),
                    BiometricPrompt.CryptoObject(cipher),
                )
            } catch (_: KeyPermanentlyInvalidatedException) {
                continuation.resume(BiometricResult.KeyInvalidated)
            } catch (e: Exception) {
                if (e.javaClass.simpleName == "KeyPermanentlyInvalidatedException") {
                    continuation.resume(BiometricResult.KeyInvalidated)
                } else {
                    continuation.resume(
                        BiometricResult.Error(
                            errorCode = -2,
                            errorMessage = e.message ?: "Failed to initiate biometric prompt",
                        ),
                    )
                }
            }
        }
    }
}

