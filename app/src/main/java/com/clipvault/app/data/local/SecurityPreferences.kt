package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inactivity duration thresholds prior to triggering automatic vault locking.
 */
enum class AutoLockTimeout(val durationMillis: Long) {
    IMMEDIATE(0L),
    SEC_30(30_000L),
    MIN_1(60_000L),
    MIN_5(300_000L),
    MIN_15(900_000L);

    companion object {
        val DEFAULT = MIN_1

        fun fromString(value: String?): AutoLockTimeout {
            if (value == null) return DEFAULT
            return try {
                valueOf(value)
            } catch (_: IllegalArgumentException) {
                DEFAULT
            }
        }
    }
}

/**
 * Timeout delays before automatically wiping secrets from the system clipboard.
 */
enum class ClearDelay(val durationMillis: Long) {
    OFF(0L),
    SEC_15(15_000L),
    SEC_30(30_000L),
    SEC_60(60_000L),
    MIN_2(120_000L);

    companion object {
        val DEFAULT = SEC_30

        fun fromString(value: String?): ClearDelay {
            if (value == null) return DEFAULT
            return try {
                valueOf(value)
            } catch (_: IllegalArgumentException) {
                DEFAULT
            }
        }
    }
}

/**
 * Ephemeral persisted record tracking an active pending clipboard clear across process lifecycles.
 * Stores only wall-clock deadline and content hash; never user text or secrets.
 */
data class PendingClearRecord(
    val deadlineEpochMs: Long,
    val writtenTextHash: String,
)

/**
 * Persisted user preferences for application-wide vault locking and screen security.
 */
data class SecuritySettings(
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.MIN_1,
    val lockOnScreenOff: Boolean = true,
    val blockScreenshotsGlobally: Boolean = false,
    val clearDelay: ClearDelay = ClearDelay.SEC_30,
    val clearOnLock: Boolean = true,
    val applyToSensitiveClips: Boolean = true,
    val hideCodesUntilTapped: Boolean = false,
    val groupCodeDigits: Boolean = true,
    val showTimeWarning: Boolean = true,
)

/**
 * Access contract for reading and updating security, auto-lock, and clipboard clearing preferences.
 */
@Suppress("TooManyFunctions")
interface SecurityPreferences {
    val securitySettingsFlow: Flow<SecuritySettings>
    val pendingClearFlow: Flow<PendingClearRecord?>

    suspend fun setAutoLockTimeout(timeout: AutoLockTimeout)
    suspend fun setLockOnScreenOff(enabled: Boolean)
    suspend fun setBlockScreenshotsGlobally(enabled: Boolean)
    suspend fun setClearDelay(delay: ClearDelay)
    suspend fun setClearOnLock(enabled: Boolean)
    suspend fun setApplyToSensitiveClips(enabled: Boolean)
    suspend fun setHideCodesUntilTapped(enabled: Boolean)
    suspend fun setGroupCodeDigits(enabled: Boolean)
    suspend fun setShowTimeWarning(enabled: Boolean)
    suspend fun setPendingClear(record: PendingClearRecord?)
    suspend fun clearPendingClear()
}

private val Context.securityPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "security_preferences",
)

/**
 * Production implementation of [SecurityPreferences] backed by Jetpack DataStore.
 *
 * Fault Tolerance:
 * Resilient against IO errors and malformed values, safely falling back to secure defaults.
 */
@Singleton
@Suppress("TooManyFunctions")
class SecurityPreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : SecurityPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.securityPreferencesDataStore)

    override val securitySettingsFlow: Flow<SecuritySettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val timeoutStr = preferences[KEY_AUTO_LOCK_TIMEOUT]
            val timeout = AutoLockTimeout.fromString(timeoutStr)
            val lockOnScreenOff = preferences[KEY_LOCK_ON_SCREEN_OFF] ?: true
            val blockScreenshots = preferences[KEY_BLOCK_SCREENSHOTS_GLOBALLY] ?: false
            val clearDelayStr = preferences[KEY_CLEAR_DELAY]
            val clearDelay = ClearDelay.fromString(clearDelayStr)
            val clearOnLock = preferences[KEY_CLEAR_ON_LOCK] ?: true
            val applyToSensitiveClips = preferences[KEY_APPLY_TO_SENSITIVE_CLIPS] ?: true
            val hideCodesUntilTapped = preferences[KEY_TOTP_HIDE_UNTIL_TAPPED] ?: false
            val groupCodeDigits = preferences[KEY_TOTP_GROUP_DIGITS] ?: true
            val showTimeWarning = preferences[KEY_TOTP_SHOW_TIME_WARNING] ?: true

            SecuritySettings(
                autoLockTimeout = timeout,
                lockOnScreenOff = lockOnScreenOff,
                blockScreenshotsGlobally = blockScreenshots,
                clearDelay = clearDelay,
                clearOnLock = clearOnLock,
                applyToSensitiveClips = applyToSensitiveClips,
                hideCodesUntilTapped = hideCodesUntilTapped,
                groupCodeDigits = groupCodeDigits,
                showTimeWarning = showTimeWarning,
            )
        }

    override val pendingClearFlow: Flow<PendingClearRecord?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val deadline = preferences[KEY_PENDING_CLEAR_DEADLINE]
            val hash = preferences[KEY_PENDING_CLEAR_HASH]
            if (deadline != null && hash != null) {
                PendingClearRecord(deadlineEpochMs = deadline, writtenTextHash = hash)
            } else {
                null
            }
        }

    override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        dataStore.edit { preferences ->
            preferences[KEY_AUTO_LOCK_TIMEOUT] = timeout.name
        }
    }

    override suspend fun setLockOnScreenOff(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_LOCK_ON_SCREEN_OFF] = enabled
        }
    }

    override suspend fun setBlockScreenshotsGlobally(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_BLOCK_SCREENSHOTS_GLOBALLY] = enabled
        }
    }

    override suspend fun setClearDelay(delay: ClearDelay) {
        dataStore.edit { preferences ->
            preferences[KEY_CLEAR_DELAY] = delay.name
        }
    }

    override suspend fun setClearOnLock(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_CLEAR_ON_LOCK] = enabled
        }
    }

    override suspend fun setApplyToSensitiveClips(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_APPLY_TO_SENSITIVE_CLIPS] = enabled
        }
    }

    override suspend fun setHideCodesUntilTapped(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_TOTP_HIDE_UNTIL_TAPPED] = enabled
        }
    }

    override suspend fun setGroupCodeDigits(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_TOTP_GROUP_DIGITS] = enabled
        }
    }

    override suspend fun setShowTimeWarning(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_TOTP_SHOW_TIME_WARNING] = enabled
        }
    }

    override suspend fun setPendingClear(record: PendingClearRecord?) {
        dataStore.edit { preferences ->
            if (record != null) {
                preferences[KEY_PENDING_CLEAR_DEADLINE] = record.deadlineEpochMs
                preferences[KEY_PENDING_CLEAR_HASH] = record.writtenTextHash
            } else {
                preferences.remove(KEY_PENDING_CLEAR_DEADLINE)
                preferences.remove(KEY_PENDING_CLEAR_HASH)
            }
        }
    }

    override suspend fun clearPendingClear() {
        setPendingClear(null)
    }

    companion object {
        val KEY_AUTO_LOCK_TIMEOUT = stringPreferencesKey("security_auto_lock_timeout")
        val KEY_LOCK_ON_SCREEN_OFF = booleanPreferencesKey("security_lock_on_screen_off")
        val KEY_BLOCK_SCREENSHOTS_GLOBALLY = booleanPreferencesKey("security_block_screenshots_globally")
        val KEY_CLEAR_DELAY = stringPreferencesKey("security_clear_delay")
        val KEY_CLEAR_ON_LOCK = booleanPreferencesKey("security_clear_on_lock")
        val KEY_APPLY_TO_SENSITIVE_CLIPS = booleanPreferencesKey("security_apply_to_sensitive_clips")
        val KEY_TOTP_HIDE_UNTIL_TAPPED = booleanPreferencesKey("security_totp_hide_until_tapped")
        val KEY_TOTP_GROUP_DIGITS = booleanPreferencesKey("security_totp_group_digits")
        val KEY_TOTP_SHOW_TIME_WARNING = booleanPreferencesKey("security_totp_show_time_warning")
        val KEY_PENDING_CLEAR_DEADLINE = longPreferencesKey("security_pending_clear_deadline")
        val KEY_PENDING_CLEAR_HASH = stringPreferencesKey("security_pending_clear_hash")
    }
}
