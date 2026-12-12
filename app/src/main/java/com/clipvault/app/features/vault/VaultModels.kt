package com.clipvault.app.features.vault

import androidx.annotation.StringRes
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.features.totp.TotpConfig
import androidx.annotation.Keep
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Arrays
import java.util.Locale

/**
 * Supported entry types in the encrypted vault.
 */
@Keep
enum class VaultEntryType {
    LOGIN,
    SECURE_NOTE,
    CARD,
    WIFI,
    IDENTITY,
}

/**
 * Wi-Fi authentication / encryption protocols.
 */
enum class WifiSecurity {
    OPEN,
    WEP,
    WPA_WPA2,
    WPA3,
}

/**
 * Arbitrary key-value field attached to login or identity payloads.
 *
 * @property label User-facing field name (e.g. "PIN", "Security Question").
 * @property value Secret or sensitive field value.
 * @property isHidden True if the UI should obscure the value behind dots/masking by default.
 */
@Serializable
data class CustomField(
    val label: String = "",
    val value: String = "",
    val isHidden: Boolean = false,
) {
    override fun toString(): String =
        "CustomField(label='$label', isHidden=$isHidden, value=<redacted>)"
}

/**
 * Sealed contract representing strongly-typed decrypted vault payloads.
 *
 * Security & Memory Hygiene Notice:
 * Sensitive fields (passwords, pin numbers, note bodies) are represented as [String]
 * in the decrypted domain model for interoperability with Jetpack Compose, Kotlin serialization,
 * and standard UI text state. Because the JVM runtime does not guarantee immediate zeroing
 * of immutable String memory, decrypted payload instances are strictly ephemeral:
 * 1. They are held in memory ONLY while the vault is in [com.clipvault.app.security.LockState.Unlocked].
 * 2. They are NEVER cached across calls in the repository.
 * 3. Intermediate serialization ByteArrays are overwritten with zeroes immediately after use.
 * 4. All [toString] implementations are redacted to prevent accidental leakage in log outputs.
 */
@Serializable
sealed interface VaultPayload {

    val schemaVersion: Int
        get() = CURRENT_SCHEMA_VERSION

    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}

/**
 * Credentials for account logins, web portals, and services.
 */
@Serializable
@SerialName("LOGIN")
data class LoginPayload(
    val username: String? = null,
    val password: String? = null,
    val urls: List<String> = emptyList(),
    val linkedApps: List<String> = emptyList(),
    val notes: String? = null,
    val totpSecret: String? = null,
    val totpConfig: TotpConfig? = null,
    val totpIssuer: String? = null,
    val customFields: List<CustomField> = emptyList(),
    val passwordChangedAt: Long? = null,
    override val schemaVersion: Int = VaultPayload.CURRENT_SCHEMA_VERSION,
) : VaultPayload {
    override fun toString(): String = "LoginPayload(<redacted>)"
}

/**
 * Free-form encrypted text note.
 */
@Serializable
@SerialName("SECURE_NOTE")
data class SecureNotePayload(
    val body: String = "",
    override val schemaVersion: Int = VaultPayload.CURRENT_SCHEMA_VERSION,
) : VaultPayload {
    override fun toString(): String = "SecureNotePayload(<redacted>)"
}

/**
 * Credit, debit, and payment cards.
 */
@Serializable
@SerialName("CARD")
data class CardPayload(
    val cardholder: String? = null,
    val number: String? = null,
    val expiryMonth: Int? = null,
    val expiryYear: Int? = null,
    val cvv: String? = null,
    val pin: String? = null,
    val notes: String? = null,
    override val schemaVersion: Int = VaultPayload.CURRENT_SCHEMA_VERSION,
) : VaultPayload {
    override fun toString(): String = "CardPayload(<redacted>)"
}

/**
 * Wireless network credentials and configuration.
 */
@Serializable
@SerialName("WIFI")
data class WifiPayload(
    val ssid: String = "",
    val password: String? = null,
    val security: WifiSecurity = WifiSecurity.WPA_WPA2,
    val notes: String? = null,
    val passwordChangedAt: Long? = null,
    override val schemaVersion: Int = VaultPayload.CURRENT_SCHEMA_VERSION,
) : VaultPayload {
    override fun toString(): String = "WifiPayload(<redacted>)"
}

/**
 * Personal identity documents (passports, driver's licenses, SSN/national IDs).
 */
@Serializable
@SerialName("IDENTITY")
data class IdentityPayload(
    val label: String? = null,
    val idNumber: String? = null,
    val fullName: String? = null,
    val dateOfBirth: String? = null,
    val notes: String? = null,
    val customFields: List<CustomField> = emptyList(),
    override val schemaVersion: Int = VaultPayload.CURRENT_SCHEMA_VERSION,
) : VaultPayload {
    override fun toString(): String = "IdentityPayload(<redacted>)"
}

/**
 * Result of parsing and deserializing a serialized vault payload JSON.
 */
sealed interface PayloadDecodeResult {
    data class Success(val payload: VaultPayload) : PayloadDecodeResult
    data class UnsupportedVersion(val version: Int) : PayloadDecodeResult
    data class Malformed(val error: String) : PayloadDecodeResult
}

/**
 * Robust JSON serializer for [VaultPayload] instances supporting schema versioning,
 * field forward-compatibility (unknown keys ignored), and immediate memory wiping of intermediate byte arrays.
 */
object VaultPayloadJson {

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Serializes [payload] into a UTF-8 [ByteArray].
     */
    fun encodeToBytes(payload: VaultPayload): ByteArray {
        val string = json.encodeToString(VaultPayload.serializer(), payload)
        return string.toByteArray(Charsets.UTF_8)
    }

    /**
     * Safely decodes [bytes] into a [PayloadDecodeResult].
     *
     * Wipes [bytes] with zeroes if [wipeSource] is true after parsing.
     */
    fun decodeFromBytes(bytes: ByteArray, wipeSource: Boolean = false): PayloadDecodeResult {
        return try {
            val string = String(bytes, Charsets.UTF_8)
            decodeFromString(string)
        } finally {
            if (wipeSource) {
                Arrays.fill(bytes, 0.toByte())
            }
        }
    }

    /**
     * Decodes a JSON string into a [PayloadDecodeResult].
     */
    @Suppress("TooGenericExceptionCaught")
    fun decodeFromString(jsonString: String): PayloadDecodeResult {
        return try {
            val element = json.parseToJsonElement(jsonString)
            if (element !is JsonObject) {
                return PayloadDecodeResult.Malformed("Expected JSON object root")
            }

            val version = element["schemaVersion"]?.jsonPrimitive?.intOrNull
                ?: VaultPayload.CURRENT_SCHEMA_VERSION

            if (version > VaultPayload.CURRENT_SCHEMA_VERSION) {
                return PayloadDecodeResult.UnsupportedVersion(version)
            }

            val payload = json.decodeFromJsonElement(VaultPayload.serializer(), element)
            PayloadDecodeResult.Success(payload)
        } catch (e: Exception) {
            PayloadDecodeResult.Malformed(e.message ?: "Failed to parse payload JSON")
        }
    }
}

/**
 * Full domain representation of an unlocked vault entry.
 */
data class VaultEntry(
    val id: Long = 0L,
    val type: VaultEntryType,
    val title: String,
    val payload: VaultPayload,
    val folderId: Long? = null,
    val isFavorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val lastUsedAt: Long? = null,
)

/**
 * Lightweight summary of a vault entry suitable for list presentation without decrypting the payload.
 */
data class VaultEntrySummary(
    val id: Long,
    val type: VaultEntryType,
    val title: String,
    val subtitle: String? = null,
    val isFavorite: Boolean = false,
    val updatedAt: Long,
    val folderId: Long? = null,
    val isCorrupted: Boolean = false,
)

/**
 * Result wrapper for vault repository operations.
 */
sealed interface VaultResult<out T> {
    data class Success<out T>(val data: T) : VaultResult<T>
    data object Locked : VaultResult<Nothing>
    data object NotFound : VaultResult<Nothing>
    data class Failure(val error: VaultError) : VaultResult<Nothing>

    val isSuccess: Boolean
        get() = this is Success

    fun getOrNull(): T? = (this as? Success)?.data
}

/**
 * Categorical failures that can occur during vault access and cryptographic operations.
 */
sealed interface VaultError {
    /** Payload decryption or authentication tag verification failed. */
    data object Corrupted : VaultError

    /** The payload was encrypted under a newer schema version not supported by this build. */
    data class UnsupportedPayloadVersion(val version: Int) : VaultError

    /** User input failed client-side validation rules. */
    data class ValidationFailed(val reason: String) : VaultError

    /** SQLite storage error occurred. */
    data class StorageError(val cause: Throwable? = null) : VaultError

    /** Key derivation or cipher failure. */
    data class CryptoFailure(val message: String) : VaultError
}

/**
 * Filter categories for the Vault list.
 */
enum class VaultFilter(
    @param:StringRes val labelRes: Int,
    val type: VaultEntryType? = null,
    val isFavorites: Boolean = false,
) {
    ALL(R.string.vault_type_all),
    FAVORITES(R.string.vault_type_favorites, isFavorites = true),
    LOGINS(R.string.vault_type_login, type = VaultEntryType.LOGIN),
    NOTES(R.string.vault_type_secure_note, type = VaultEntryType.SECURE_NOTE),
    CARDS(R.string.vault_type_card, type = VaultEntryType.CARD),
    WIFI(R.string.vault_type_wifi, type = VaultEntryType.WIFI),
    IDENTITIES(R.string.vault_type_identity, type = VaultEntryType.IDENTITY);
}

/**
 * Pure formatting utilities for Vault UI elements.
 */
object VaultUiFormatters {

    private const val ONE_DAY_MILLIS = 86_400_000L

    /**
     * Formats an epoch millisecond timestamp into a human-readable date/time string.
     */
    fun formatTimestamp(
        timestampMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (timestampMillis <= 0L) return ""
        val zdt = Instant.ofEpochMilli(timestampMillis).atZone(zoneId)
        val pattern = "MMM d, yyyy h:mm a"
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(zdt)
    }

    /**
     * Calculates days remaining before a trashed item is permanently purged according to [retention].
     *
     * Returns null if retention is [TrashRetention.NEVER] or [retention.days] is null.
     */
    fun calculateDaysRemaining(
        trashedAtMillis: Long,
        retention: TrashRetention,
        nowMillis: Long,
    ): Int? {
        val totalDays = retention.days ?: return null
        val elapsedMillis = (nowMillis - trashedAtMillis).coerceAtLeast(0L)
        val elapsedDays = (elapsedMillis / ONE_DAY_MILLIS).toInt()
        val remaining = totalDays - elapsedDays
        return remaining.coerceAtLeast(1)
    }
}

