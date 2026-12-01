package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Domain matching mode for matching web credentials.
 */
enum class MatchingMode {
    /**
     * Matches when registrable domains are identical according to the Public Suffix List
     * (e.g. login.example.com and auth.example.com match example.com).
     */
    BASE_DOMAIN,

    /**
     * Matches only when exact hosts are identical.
     */
    EXACT_HOST,
}

/**
 * Persisted user preferences controlling the Autofill service.
 */
data class AutofillSettings(
    val matchingMode: MatchingMode = MatchingMode.BASE_DOMAIN,
    val allowOnNonHttps: Boolean = false,
    val offerToSaveLogins: Boolean = true,
    val showUnlockPrompt: Boolean = true,
    val blocklist: Set<String> = emptySet(),
)

/**
 * Access contract for autofill preferences.
 */
interface AutofillPreferences {
    val settingsFlow: Flow<AutofillSettings>

    suspend fun setMatchingMode(mode: MatchingMode)
    suspend fun setAllowOnNonHttps(allow: Boolean)
    suspend fun setOfferToSaveLogins(offer: Boolean)
    suspend fun setShowUnlockPrompt(show: Boolean)
    suspend fun addToBlocklist(item: String): Boolean
    suspend fun removeFromBlocklist(item: String)
    suspend fun clearBlocklist()
}

private val Context.autofillPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_autofill_preferences",
)

/**
 * Jetpack DataStore implementation of [AutofillPreferences] with safe defaults on I/O errors.
 */
@Singleton
class AutofillPreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : AutofillPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.autofillPreferencesDataStore)

    override val settingsFlow: Flow<AutofillSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val modeStr = prefs[KEY_MATCHING_MODE]
            val mode = if (modeStr == MatchingMode.EXACT_HOST.name) {
                MatchingMode.EXACT_HOST
            } else {
                MatchingMode.BASE_DOMAIN
            }

            AutofillSettings(
                matchingMode = mode,
                allowOnNonHttps = prefs[KEY_ALLOW_NON_HTTPS] ?: false,
                offerToSaveLogins = prefs[KEY_OFFER_TO_SAVE] ?: true,
                showUnlockPrompt = prefs[KEY_SHOW_UNLOCK_PROMPT] ?: true,
                blocklist = prefs[KEY_BLOCKLIST] ?: emptySet(),
            )
        }

    override suspend fun setMatchingMode(mode: MatchingMode) {
        dataStore.edit { prefs ->
            prefs[KEY_MATCHING_MODE] = mode.name
        }
    }

    override suspend fun setAllowOnNonHttps(allow: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ALLOW_NON_HTTPS] = allow
        }
    }

    override suspend fun setOfferToSaveLogins(offer: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_OFFER_TO_SAVE] = offer
        }
    }

    override suspend fun setShowUnlockPrompt(show: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_UNLOCK_PROMPT] = show
        }
    }

    override suspend fun addToBlocklist(item: String): Boolean {
        val normalized = item.trim().lowercase()
        if (normalized.isBlank() || !isValidBlocklistItem(normalized)) {
            return false
        }
        var added = false
        dataStore.edit { prefs ->
            val current = prefs[KEY_BLOCKLIST] ?: emptySet()
            if (current.size >= MAX_BLOCKLIST_ITEMS && !current.contains(normalized)) {
                added = false
            } else {
                prefs[KEY_BLOCKLIST] = current + normalized
                added = true
            }
        }
        return added
    }

    override suspend fun removeFromBlocklist(item: String) {
        val normalized = item.trim().lowercase()
        dataStore.edit { prefs ->
            val current = prefs[KEY_BLOCKLIST] ?: emptySet()
            prefs[KEY_BLOCKLIST] = current - normalized
        }
    }

    override suspend fun clearBlocklist() {
        dataStore.edit { prefs ->
            prefs[KEY_BLOCKLIST] = emptySet()
        }
    }

    companion object {
        const val MAX_BLOCKLIST_ITEMS = 200

        private val DOMAIN_REGEX = Regex(
            "^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9][a-z0-9-]{0,61}[a-z0-9]$",
        )
        private val PACKAGE_REGEX = Regex(
            "^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$",
        )

        fun isValidBlocklistItem(value: String): Boolean {
            val trimmed = value.trim()
            if (trimmed.length > 255) return false
            if (trimmed == "localhost") return true
            return DOMAIN_REGEX.matches(trimmed) || PACKAGE_REGEX.matches(trimmed)
        }

        val KEY_MATCHING_MODE = stringPreferencesKey("autofill_matching_mode")
        val KEY_ALLOW_NON_HTTPS = booleanPreferencesKey("autofill_allow_non_https")
        val KEY_OFFER_TO_SAVE = booleanPreferencesKey("autofill_offer_to_save")
        val KEY_SHOW_UNLOCK_PROMPT = booleanPreferencesKey("autofill_show_unlock_prompt")
        val KEY_BLOCKLIST = stringSetPreferencesKey("autofill_blocklist")
    }
}

