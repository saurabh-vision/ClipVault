package com.clipvault.app.features.scan

import com.clipvault.app.features.totp.TotpConfig
import java.security.SecureRandom

/**
 * Ephemeral payload carried from offline scan into vault entry creation or import.
 */
sealed class ScanHandoffPayload {
    data class LoginDraft(
        val secret: String,
        val issuer: String?,
        val account: String?,
        val config: TotpConfig,
        val title: String?,
    ) : ScanHandoffPayload()

    data class WifiDraft(
        val ssid: String,
        val password: String?,
        val security: String,
        val hidden: Boolean,
    ) : ScanHandoffPayload()

    data class MigrationDraft(
        val uris: List<String>,
    ) : ScanHandoffPayload()
}

/**
 * Ephemeral entry in [ScanHandoffHolder] with time-to-live enforcement.
 */
data class ScanHandoffEntry(
    val token: String,
    val payload: ScanHandoffPayload,
    val createdAt: Long,
    val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) {
    fun isExpired(now: Long): Boolean = (now - createdAt) > ttlMillis

    companion object {
        const val DEFAULT_TTL_MILLIS = 120_000L // 2 minutes
    }
}

/**
 * Single-slot, in-memory temporary holder for passing scanned credentials into the vault.
 *
 * Guarantees:
 * - 2-minute time-to-live (TTL).
 * - Secure random opaque token (data never passed in bundle/intent/navigation args).
 * - Wiped immediately upon consumption, timeout, vault lock, or manual cancellation.
 */
object ScanHandoffHolder {

    private val lock = Any()
    private var currentEntry: ScanHandoffEntry? = null
    private val secureRandom = SecureRandom()

    fun store(
        payload: ScanHandoffPayload,
        now: Long = System.currentTimeMillis(),
    ): String = synchronized(lock) {
        val tokenBytes = ByteArray(24)
        secureRandom.nextBytes(tokenBytes)
        val token = tokenBytes.joinToString("") { "%02x".format(it) }

        currentEntry = ScanHandoffEntry(
            token = token,
            payload = payload,
            createdAt = now,
        )
        token
    }

    fun peek(token: String, now: Long = System.currentTimeMillis()): ScanHandoffPayload? = synchronized(lock) {
        val entry = currentEntry ?: return null
        if (entry.isExpired(now)) {
            currentEntry = null
            return null
        }
        if (entry.token != token) {
            return null
        }
        entry.payload
    }

    fun consume(token: String, now: Long = System.currentTimeMillis()): ScanHandoffPayload? = synchronized(lock) {
        val entry = currentEntry ?: return null
        if (entry.isExpired(now)) {
            currentEntry = null
            return null
        }
        if (entry.token != token) {
            return null
        }
        currentEntry = null
        entry.payload
    }

    fun wipe() = synchronized(lock) {
        currentEntry = null
    }

    fun hasPendingEntry(now: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val entry = currentEntry ?: return false
        if (entry.isExpired(now)) {
            currentEntry = null
            return false
        }
        true
    }
}

