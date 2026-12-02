package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clipvault.app.features.rules.ClipRule
import com.clipvault.app.features.rules.ExcludedApps
import com.clipvault.app.features.rules.OtpExpiry
import com.clipvault.app.features.rules.RuleValidation
import com.clipvault.app.features.rules.RulesJsonSerializer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handling strategy for clips classified with sensitive data (payment cards, secrets, IDs).
 */
enum class SensitiveHandling {
    /**
     * Save the clip, but mark it as sensitive so it remains masked until explicitly confirmed.
     */
    SAVE_MASKED,

    /**
     * Do not save the clip to history at all.
     */
    DONT_SAVE,
}

/**
 * Persisted user preferences for automatic clipboard capture, exclusions, and OTP expiry.
 */
data class CaptureSettings(
    val autoCaptureEnabled: Boolean = true,
    val pauseCaptureUntil: Long? = null,
    val saveSystemSensitive: Boolean = false,
    val skipIncognitoFields: Boolean = true,
    val sensitiveHandling: SensitiveHandling = SensitiveHandling.SAVE_MASKED,
    val showSavedIndicator: Boolean = true,
    val showShareConfirmation: Boolean = true,
    val excludedPackages: Set<String> = emptySet(),
    val hideClipsInExcludedApps: Boolean = true,
    val otpExpiry: OtpExpiry = OtpExpiry.MIN_10,
    val ongoingNotificationEnabled: Boolean = false,
) {
    /**
     * Returns true if capture is currently paused according to [nowMillis].
     */
    fun isPaused(nowMillis: Long): Boolean =
        pauseCaptureUntil != null && pauseCaptureUntil > nowMillis
}

/**
 * Persisted state of clip rules including tolerant parse-error signaling.
 * If [rulesParseError] is true, the raw persisted string is preserved intact until explicit reset.
 */
data class RulesPreferenceState(
    val rules: List<ClipRule> = emptyList(),
    val rulesParseError: Boolean = false,
)

/**
 * Access layer for persisting automatic clipboard capture, excluded-app, and rule configuration.
 */
@Suppress("TooManyFunctions")
interface CapturePreferences {
    val captureSettingsFlow: Flow<CaptureSettings>
    val rulesStateFlow: Flow<RulesPreferenceState>
    suspend fun setAutoCaptureEnabled(enabled: Boolean)
    suspend fun setPauseCaptureUntil(untilMillis: Long?)
    suspend fun setSaveSystemSensitive(save: Boolean)
    suspend fun setSkipIncognitoFields(skip: Boolean)
    suspend fun setSensitiveHandling(handling: SensitiveHandling)
    suspend fun setShowSavedIndicator(show: Boolean)
    suspend fun setShowShareConfirmation(show: Boolean)
    suspend fun setExcludedPackages(packages: Set<String>): Result<Unit>
    suspend fun addExcludedPackage(packageName: String): Result<Unit>
    suspend fun removeExcludedPackage(packageName: String)
    suspend fun setHideClipsInExcludedApps(hide: Boolean)
    suspend fun setOtpExpiry(expiry: OtpExpiry)
    suspend fun setOngoingNotificationEnabled(enabled: Boolean)
    suspend fun setRules(rules: List<ClipRule>): Result<Unit>
    suspend fun resetRules()
    suspend fun readRawRulesJson(): String?
}

private val Context.capturePreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "capture_preferences",
)

/**
 * Persists automatic clipboard capture preferences with safe fallbacks for missing or corrupted data.
 */
@Singleton
@Suppress("TooManyFunctions")
class CapturePreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : CapturePreferences {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context.capturePreferencesDataStore)

    private val safeDataFlow: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    override val captureSettingsFlow: Flow<CaptureSettings> = safeDataFlow.map { preferences ->
        val autoEnabled = preferences[KEY_AUTO_CAPTURE_ENABLED] ?: true
        val pauseUntil = preferences[KEY_PAUSE_CAPTURE_UNTIL]
        val saveSensitive = preferences[KEY_SAVE_SYSTEM_SENSITIVE] ?: false
        val skipIncognito = preferences[KEY_SKIP_INCOGNITO_FIELDS] ?: true
        val sensitiveHandlingStr = preferences[KEY_SENSITIVE_HANDLING]
        val showIndicator = preferences[KEY_SHOW_SAVED_INDICATOR] ?: true
        val showConfirmation = preferences[KEY_SHOW_SHARE_CONFIRMATION] ?: true
        val rawExcluded = preferences[KEY_EXCLUDED_PACKAGES] ?: emptySet()
        val hideInExcluded = preferences[KEY_HIDE_CLIPS_IN_EXCLUDED_APPS] ?: true
        val otpExpiryRaw = preferences[KEY_OTP_EXPIRY]
        val ongoingNotification = preferences[KEY_ONGOING_NOTIFICATION] ?: false

        val handling = sensitiveHandlingStr?.let { raw ->
            runCatching { SensitiveHandling.valueOf(raw) }.getOrNull()
        } ?: SensitiveHandling.SAVE_MASKED

        val otpExpiry = otpExpiryRaw?.let { raw ->
            runCatching { OtpExpiry.valueOf(raw) }.getOrNull()
        } ?: OtpExpiry.MIN_10

        CaptureSettings(
            autoCaptureEnabled = autoEnabled,
            pauseCaptureUntil = pauseUntil,
            saveSystemSensitive = saveSensitive,
            skipIncognitoFields = skipIncognito,
            sensitiveHandling = handling,
            showSavedIndicator = showIndicator,
            showShareConfirmation = showConfirmation,
            excludedPackages = ExcludedApps.sanitizeStoredPackages(rawExcluded),
            hideClipsInExcludedApps = hideInExcluded,
            otpExpiry = otpExpiry,
            ongoingNotificationEnabled = ongoingNotification,
        )
    }

    override val rulesStateFlow: Flow<RulesPreferenceState> = safeDataFlow.map { preferences ->
        val rawJson = preferences[KEY_RULES_JSON]
        val decoded = RulesJsonSerializer.decode(rawJson)
        RulesPreferenceState(
            rules = decoded.rules,
            rulesParseError = decoded.parseError,
        )
    }

    override suspend fun setAutoCaptureEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_AUTO_CAPTURE_ENABLED] = enabled
        }
    }

    override suspend fun setPauseCaptureUntil(untilMillis: Long?) {
        dataStore.edit { preferences ->
            if (untilMillis == null) {
                preferences.remove(KEY_PAUSE_CAPTURE_UNTIL)
            } else {
                preferences[KEY_PAUSE_CAPTURE_UNTIL] = untilMillis
            }
        }
    }

    override suspend fun setSaveSystemSensitive(save: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_SAVE_SYSTEM_SENSITIVE] = save
        }
    }

    override suspend fun setSkipIncognitoFields(skip: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_SKIP_INCOGNITO_FIELDS] = skip
        }
    }

    override suspend fun setSensitiveHandling(handling: SensitiveHandling) {
        dataStore.edit { preferences ->
            preferences[KEY_SENSITIVE_HANDLING] = handling.name
        }
    }

    override suspend fun setShowSavedIndicator(show: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_SHOW_SAVED_INDICATOR] = show
        }
    }

    override suspend fun setShowShareConfirmation(show: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_SHOW_SHARE_CONFIRMATION] = show
        }
    }

    override suspend fun setExcludedPackages(packages: Set<String>): Result<Unit> {
        val cleaned = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (cleaned.size > ExcludedApps.MAX_EXCLUDED_PACKAGES) {
            return Result.failure(IllegalArgumentException("Maximum excluded apps limit reached"))
        }
        val invalid = cleaned.firstOrNull { !ExcludedApps.isValidPackageName(it) }
        if (invalid != null) {
            return Result.failure(IllegalArgumentException("Invalid package name: $invalid"))
        }
        dataStore.edit { preferences ->
            preferences[KEY_EXCLUDED_PACKAGES] = cleaned
        }
        return Result.success(Unit)
    }

    override suspend fun addExcludedPackage(packageName: String): Result<Unit> {
        val trimmed = packageName.trim()
        var failure: IllegalArgumentException? = null
        dataStore.edit { preferences ->
            val current = ExcludedApps.sanitizeStoredPackages(
                preferences[KEY_EXCLUDED_PACKAGES] ?: emptySet(),
            )
            val error = ExcludedApps.validatePackageInput(trimmed, current)
            if (error != null) {
                failure = IllegalArgumentException(error.name)
            } else {
                preferences[KEY_EXCLUDED_PACKAGES] = current + trimmed
            }
        }
        return failure?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    override suspend fun removeExcludedPackage(packageName: String) {
        val trimmed = packageName.trim()
        dataStore.edit { preferences ->
            val current = preferences[KEY_EXCLUDED_PACKAGES] ?: emptySet()
            preferences[KEY_EXCLUDED_PACKAGES] = current - trimmed
        }
    }

    override suspend fun setHideClipsInExcludedApps(hide: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_HIDE_CLIPS_IN_EXCLUDED_APPS] = hide
        }
    }

    override suspend fun setOtpExpiry(expiry: OtpExpiry) {
        dataStore.edit { preferences ->
            preferences[KEY_OTP_EXPIRY] = expiry.name
        }
    }

    override suspend fun setOngoingNotificationEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_ONGOING_NOTIFICATION] = enabled
        }
    }

    override suspend fun setRules(rules: List<ClipRule>): Result<Unit> {
        if (rules.size > RuleValidation.MAX_RULES) {
            return Result.failure(IllegalArgumentException("Maximum ${RuleValidation.MAX_RULES} rules allowed"))
        }
        val encodedResult = RulesJsonSerializer.encode(rules)
        val jsonStr = encodedResult.getOrElse { return Result.failure(it) }
        dataStore.edit { preferences ->
            preferences[KEY_RULES_JSON] = jsonStr
        }
        return Result.success(Unit)
    }

    override suspend fun resetRules() {
        dataStore.edit { preferences ->
            preferences.remove(KEY_RULES_JSON)
        }
    }

    override suspend fun readRawRulesJson(): String? = safeDataFlow.first()[KEY_RULES_JSON]

    internal suspend fun writeRawRulesJsonForTest(raw: String) {
        dataStore.edit { preferences ->
            preferences[KEY_RULES_JSON] = raw
        }
    }

    companion object {
        private val KEY_AUTO_CAPTURE_ENABLED = booleanPreferencesKey("auto_capture_enabled")
        private val KEY_PAUSE_CAPTURE_UNTIL = longPreferencesKey("pause_capture_until")
        private val KEY_SAVE_SYSTEM_SENSITIVE = booleanPreferencesKey("save_system_sensitive")
        private val KEY_SKIP_INCOGNITO_FIELDS = booleanPreferencesKey("skip_incognito_fields")
        private val KEY_SENSITIVE_HANDLING = stringPreferencesKey("sensitive_handling")
        private val KEY_SHOW_SAVED_INDICATOR = booleanPreferencesKey("show_saved_indicator")
        private val KEY_SHOW_SHARE_CONFIRMATION = booleanPreferencesKey("show_share_confirmation")
        private val KEY_EXCLUDED_PACKAGES = stringSetPreferencesKey("excluded_packages")
        private val KEY_HIDE_CLIPS_IN_EXCLUDED_APPS = booleanPreferencesKey("hide_clips_in_excluded_apps")
        private val KEY_OTP_EXPIRY = stringPreferencesKey("otp_expiry")
        private val KEY_ONGOING_NOTIFICATION = booleanPreferencesKey("ongoing_notification_enabled")
        internal val KEY_RULES_JSON = stringPreferencesKey("clip_rules_json")
    }
}
