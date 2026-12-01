package com.clipvault.app.features.autofill

import android.view.autofill.AutofillId
import com.clipvault.app.data.local.MatchingMode
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import java.security.SecureRandom

/**
 * Semantic role of an autofill field.
 */
enum class FieldRole {
    USERNAME,
    EMAIL,
    PASSWORD,
    NEW_PASSWORD,
    OTHER,
}

/**
 * Plain JVM-testable data representation of a view node in an AssistStructure.
 */
data class FieldNode(
    val autofillId: AutofillId?,
    val autofillHints: List<String> = emptyList(),
    val inputType: Int = 0,
    val htmlTag: String? = null,
    val htmlAttributes: Map<String, String> = emptyMap(),
    val idEntry: String? = null,
    val hint: String? = null,
    val className: String? = null,
    val isFocused: Boolean = false,
    val importantForAutofill: Boolean = true,
    val isVisible: Boolean = true,
    val webDomain: String? = null,
    val webScheme: String? = null,
    val depth: Int = 0,
    val order: Int = 0,
    val role: FieldRole = FieldRole.OTHER,
    val textValue: String? = null,
)

/**
 * Result of analyzing the fields in a login or credential form.
 */
data class ParsedForm(
    val targetField: FieldNode,
    val usernameField: FieldNode? = null,
    val passwordField: FieldNode? = null,
    val hasNewPassword: Boolean = false,
    val allFields: List<FieldNode> = emptyList(),
) {
    val isUsernameOnlyStep: Boolean
        get() = usernameField != null && passwordField == null

    val isPasswordOnlyStep: Boolean
        get() = passwordField != null && usernameField == null

    val isFullLoginForm: Boolean
        get() = usernameField != null && passwordField != null
}

/**
 * Origin identity of an autofill request (web domain + scheme, or Android package name).
 */
data class RequestIdentity(
    val packageName: String,
    val webDomain: String? = null,
    val webScheme: String? = null,
) {
    val isWeb: Boolean
        get() = !webDomain.isNullOrBlank()

    val displayHostOrApp: String
        get() = webDomain ?: packageName
}

/**
 * Modes supported by [AutofillAuthActivity].
 */
enum class AutofillAuthMode {
    UNLOCK_AND_FILL,
    FILL_ENTRY,
    SEARCH,
    SAVE_CONFIRM,
}

/**
 * Quality ranking of an autofill credential match.
 */
enum class MatchQuality {
    EXACT_HOST,
    BASE_DOMAIN,
    LINKED_APP,
}

/**
 * Presentation metadata for an unlocked vault entry matched for autofill.
 * Real secrets (password) are never stored here.
 */
data class AutofillMatchResult(
    val entryId: Long,
    val title: String,
    val maskedUsername: String,
    val quality: MatchQuality,
    val isFavorite: Boolean = false,
    val lastUsedAt: Long = 0L,
)

/**
 * Ephemeral credential captured during onSaveRequest awaiting user confirmation.
 */
data class PendingSaveEntry(
    val token: String,
    val identity: RequestIdentity,
    val username: String?,
    val password: String?,
    val createdAt: Long,
    val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) {
    fun isExpired(now: Long): Boolean = (now - createdAt) > ttlMillis

    companion object {
        const val DEFAULT_TTL_MILLIS = 120_000L // 2 minutes
    }
}

/**
 * Memory-only, single-slot temporary storage for credentials awaiting save confirmation.
 * Enforces a 2-minute TTL, secure random access token, and immediate wiping upon consumption or timeout.
 */
object PendingSaveHolder {
    private val lock = Any()
    private var currentEntry: PendingSaveEntry? = null
    private val secureRandom = SecureRandom()

    fun store(
        identity: RequestIdentity,
        username: String?,
        password: String?,
        now: Long = System.currentTimeMillis(),
    ): String = synchronized(lock) {
        val tokenBytes = ByteArray(24)
        secureRandom.nextBytes(tokenBytes)
        val token = tokenBytes.joinToString("") { "%02x".format(it) }

        currentEntry = PendingSaveEntry(
            token = token,
            identity = identity,
            username = username?.takeIf { it.isNotBlank() },
            password = password?.takeIf { it.isNotBlank() },
            createdAt = now,
        )
        token
    }

    fun retrieveAndWipe(token: String, now: Long = System.currentTimeMillis()): PendingSaveEntry? = synchronized(lock) {
        val entry = currentEntry ?: return null
        if (entry.isExpired(now)) {
            currentEntry = null
            return null
        }
        if (entry.token != token) {
            return null
        }
        currentEntry = null
        entry
    }

    fun peek(token: String, now: Long = System.currentTimeMillis()): PendingSaveEntry? = synchronized(lock) {
        val entry = currentEntry ?: return null
        if (entry.isExpired(now)) {
            currentEntry = null
            return null
        }
        if (entry.token != token) {
            return null
        }
        entry
    }

    fun clear() = synchronized(lock) {
        currentEntry = null
    }
}


/**
 * High-level fill decision computed from form, identity, security state, and matches.
 */
sealed interface AutofillDecision {
    data object NoResponse : AutofillDecision
    data class SaveOnly(val offerSave: Boolean) : AutofillDecision
    data object UnlockPrompt : AutofillDecision
    data class FillEntries(
        val entries: List<AutofillMatchResult>,
        val includeSearch: Boolean,
    ) : AutofillDecision
}

/**
 * Resolution for saving/updating a pending credential.
 */
sealed interface SaveTargetResolution {
    data object AlreadySaved : SaveTargetResolution
    data class CanUpdate(val existingEntry: VaultEntry) : SaveTargetResolution
    data object SaveAsNew : SaveTargetResolution
}

/**
 * Helper to resolve save/update actions against existing entries without disclosing secrets.
 */
object AutofillSaveHelper {
    fun resolveSaveTarget(
        pending: PendingSaveEntry,
        entries: List<VaultEntry>,
        psl: PublicSuffixList,
    ): SaveTargetResolution {
        val identity = pending.identity
        for (entry in entries) {
            val payload = entry.payload as? LoginPayload ?: continue
            val isSameIdentity = if (identity.isWeb) {
                DomainMatcher.matchesIdentity(
                    identity = identity,
                    payload = payload,
                    psl = psl,
                    mode = MatchingMode.BASE_DOMAIN,
                    allowOnNonHttps = true,
                ) != null
            } else {
                payload.linkedApps.contains(identity.packageName)
            }

            if (isSameIdentity && payload.username.equals(pending.username, ignoreCase = true)) {
                return if (payload.password == pending.password) {
                    SaveTargetResolution.AlreadySaved
                } else {
                    SaveTargetResolution.CanUpdate(entry)
                }
            }
        }
        return SaveTargetResolution.SaveAsNew
    }
}
