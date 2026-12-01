package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clipvault.app.features.health.HealthSettings
import com.clipvault.app.features.health.IssueType
import com.clipvault.app.features.health.OldPasswordThreshold
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Access contract for configuring security scan policies and tracking ignored issues.
 */
interface HealthPreferences {
    val settingsFlow: Flow<HealthSettings>
    val ignoredIssuesFlow: Flow<Set<String>>

    suspend fun ignore(entryId: Long, type: IssueType)
    suspend fun unignore(entryId: Long, type: IssueType)
    suspend fun clearAllIgnored()
    suspend fun pruneMissing(existingIds: Set<Long>)
    suspend fun clearPasswordIgnores(entryId: Long)
    suspend fun setOldPasswordThreshold(threshold: OldPasswordThreshold)
    suspend fun setSuggestTotp(enabled: Boolean)
}

private val Context.healthDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_health_preferences",
)

/**
 * Jetpack DataStore implementation of [HealthPreferences].
 */
@Singleton
class HealthPreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : HealthPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.healthDataStore)

    private companion object {
        val KEY_OLD_THRESHOLD_DAYS = intPreferencesKey("health_old_threshold_days")
        val KEY_SUGGEST_TOTP = booleanPreferencesKey("health_suggest_totp")
        val KEY_IGNORED_ISSUES = stringSetPreferencesKey("health_ignored_issues")

        val PASSWORD_RELATED_ISSUES = setOf(
            IssueType.WEAK.name,
            IssueType.COMMON.name,
            IssueType.REUSED.name,
            IssueType.OLD.name,
        )
    }

    override val settingsFlow: Flow<HealthSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val days = prefs[KEY_OLD_THRESHOLD_DAYS] ?: OldPasswordThreshold.DEFAULT.days
            val suggestTotp = prefs[KEY_SUGGEST_TOTP] ?: false
            HealthSettings(
                oldPasswordThreshold = OldPasswordThreshold.fromDays(days),
                suggestTotp = suggestTotp,
            )
        }

    override val ignoredIssuesFlow: Flow<Set<String>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            prefs[KEY_IGNORED_ISSUES] ?: emptySet()
        }

    override suspend fun ignore(entryId: Long, type: IssueType) {
        val key = "$entryId:${type.name}"
        dataStore.edit { prefs ->
            val current = prefs[KEY_IGNORED_ISSUES]?.toMutableSet() ?: mutableSetOf()
            current.add(key)
            prefs[KEY_IGNORED_ISSUES] = current
        }
    }

    override suspend fun unignore(entryId: Long, type: IssueType) {
        val key = "$entryId:${type.name}"
        dataStore.edit { prefs ->
            val current = prefs[KEY_IGNORED_ISSUES]?.toMutableSet() ?: return@edit
            current.remove(key)
            prefs[KEY_IGNORED_ISSUES] = current
        }
    }

    override suspend fun clearAllIgnored() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_IGNORED_ISSUES)
        }
    }

    override suspend fun pruneMissing(existingIds: Set<Long>) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_IGNORED_ISSUES] ?: return@edit
            val pruned = current.filter { issueKey ->
                val id = issueKey.substringBefore(":").toLongOrNull()
                id != null && id in existingIds
            }.toSet()
            prefs[KEY_IGNORED_ISSUES] = pruned
        }
    }

    override suspend fun clearPasswordIgnores(entryId: Long) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_IGNORED_ISSUES] ?: return@edit
            val filtered = current.filterNot { issueKey ->
                val parts = issueKey.split(":")
                if (parts.size >= 2) {
                    val id = parts[0].toLongOrNull()
                    val type = parts[1]
                    id == entryId && type in PASSWORD_RELATED_ISSUES
                } else {
                    false
                }
            }.toSet()
            prefs[KEY_IGNORED_ISSUES] = filtered
        }
    }

    override suspend fun setOldPasswordThreshold(threshold: OldPasswordThreshold) {
        dataStore.edit { prefs ->
            prefs[KEY_OLD_THRESHOLD_DAYS] = threshold.days
        }
    }

    override suspend fun setSuggestTotp(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SUGGEST_TOTP] = enabled
        }
    }
}

