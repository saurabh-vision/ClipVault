package com.clipvault.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clipvault.app.features.generator.GeneratorMode
import com.clipvault.app.features.generator.PassphraseOptions
import com.clipvault.app.features.generator.PassphraseSeparator
import com.clipvault.app.features.generator.PasswordOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persisted options for password and passphrase generation.
 * Security notice: Generated secrets are NEVER persisted.
 */
data class GeneratorSettings(
    val mode: GeneratorMode = GeneratorMode.PASSWORD,
    val passwordOptions: PasswordOptions = PasswordOptions(),
    val passphraseOptions: PassphraseOptions = PassphraseOptions(),
)

/**
 * Contract for accessing and modifying generator configuration.
 */
interface GeneratorPreferences {
    val settingsFlow: Flow<GeneratorSettings>

    suspend fun setMode(mode: GeneratorMode)
    suspend fun updatePasswordOptions(options: PasswordOptions)
    suspend fun updatePassphraseOptions(options: PassphraseOptions)
    suspend fun resetToDefaults()
}

private val Context.generatorDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_generator_preferences",
)

/**
 * Jetpack DataStore implementation of [GeneratorPreferences].
 */
@Singleton
class GeneratorPreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : GeneratorPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.generatorDataStore)

    private companion object {
        val KEY_MODE = stringPreferencesKey("generator_mode")

        // Password options keys
        val KEY_PWD_LENGTH = intPreferencesKey("pwd_length")
        val KEY_PWD_UPPERCASE = booleanPreferencesKey("pwd_uppercase")
        val KEY_PWD_LOWERCASE = booleanPreferencesKey("pwd_lowercase")
        val KEY_PWD_DIGITS = booleanPreferencesKey("pwd_digits")
        val KEY_PWD_SYMBOLS = booleanPreferencesKey("pwd_symbols")
        val KEY_PWD_EXCLUDE_AMBIGUOUS = booleanPreferencesKey("pwd_exclude_ambiguous")
        val KEY_PWD_EXCLUDE_SIMILAR_SYMBOLS = booleanPreferencesKey("pwd_exclude_similar_symbols")
        val KEY_PWD_MIN_DIGITS = intPreferencesKey("pwd_min_digits")
        val KEY_PWD_MIN_SYMBOLS = intPreferencesKey("pwd_min_symbols")
        val KEY_PWD_CUSTOM_EXCLUDED = stringPreferencesKey("pwd_custom_excluded")

        // Passphrase options keys
        val KEY_PASSPHRASE_WORD_COUNT = intPreferencesKey("passphrase_word_count")
        val KEY_PASSPHRASE_SEPARATOR = stringPreferencesKey("passphrase_separator")
        val KEY_PASSPHRASE_CAPITALIZE = booleanPreferencesKey("passphrase_capitalize")
        val KEY_PASSPHRASE_INCLUDE_NUMBER = booleanPreferencesKey("passphrase_include_number")
    }

    override val settingsFlow: Flow<GeneratorSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val mode = try {
                prefs[KEY_MODE]?.let { GeneratorMode.valueOf(it) } ?: GeneratorMode.PASSWORD
            } catch (_: IllegalArgumentException) {
                GeneratorMode.PASSWORD
            }

            val separator = try {
                prefs[KEY_PASSPHRASE_SEPARATOR]?.let { PassphraseSeparator.valueOf(it) }
                    ?: PassphraseSeparator.HYPHEN
            } catch (_: IllegalArgumentException) {
                PassphraseSeparator.HYPHEN
            }

            GeneratorSettings(
                mode = mode,
                passwordOptions = PasswordOptions(
                    length = prefs[KEY_PWD_LENGTH] ?: PasswordOptions.DEFAULT_LENGTH,
                    includeUppercase = prefs[KEY_PWD_UPPERCASE] ?: true,
                    includeLowercase = prefs[KEY_PWD_LOWERCASE] ?: true,
                    includeDigits = prefs[KEY_PWD_DIGITS] ?: true,
                    includeSymbols = prefs[KEY_PWD_SYMBOLS] ?: true,
                    excludeAmbiguous = prefs[KEY_PWD_EXCLUDE_AMBIGUOUS] ?: true,
                    excludeSimilarSymbols = prefs[KEY_PWD_EXCLUDE_SIMILAR_SYMBOLS] ?: false,
                    minDigits = prefs[KEY_PWD_MIN_DIGITS] ?: 0,
                    minSymbols = prefs[KEY_PWD_MIN_SYMBOLS] ?: 0,
                    customExcluded = prefs[KEY_PWD_CUSTOM_EXCLUDED] ?: "",
                ),
                passphraseOptions = PassphraseOptions(
                    wordCount = prefs[KEY_PASSPHRASE_WORD_COUNT] ?: PassphraseOptions.DEFAULT_WORDS,
                    separator = separator,
                    capitalize = prefs[KEY_PASSPHRASE_CAPITALIZE] ?: false,
                    includeNumber = prefs[KEY_PASSPHRASE_INCLUDE_NUMBER] ?: false,
                ),
            )
        }

    override suspend fun setMode(mode: GeneratorMode) {
        dataStore.edit { prefs ->
            prefs[KEY_MODE] = mode.name
        }
    }

    override suspend fun updatePasswordOptions(options: PasswordOptions) {
        dataStore.edit { prefs ->
            prefs[KEY_PWD_LENGTH] = options.length
            prefs[KEY_PWD_UPPERCASE] = options.includeUppercase
            prefs[KEY_PWD_LOWERCASE] = options.includeLowercase
            prefs[KEY_PWD_DIGITS] = options.includeDigits
            prefs[KEY_PWD_SYMBOLS] = options.includeSymbols
            prefs[KEY_PWD_EXCLUDE_AMBIGUOUS] = options.excludeAmbiguous
            prefs[KEY_PWD_EXCLUDE_SIMILAR_SYMBOLS] = options.excludeSimilarSymbols
            prefs[KEY_PWD_MIN_DIGITS] = options.minDigits
            prefs[KEY_PWD_MIN_SYMBOLS] = options.minSymbols
            prefs[KEY_PWD_CUSTOM_EXCLUDED] = options.customExcluded
        }
    }

    override suspend fun updatePassphraseOptions(options: PassphraseOptions) {
        dataStore.edit { prefs ->
            prefs[KEY_PASSPHRASE_WORD_COUNT] = options.wordCount
            prefs[KEY_PASSPHRASE_SEPARATOR] = options.separator.name
            prefs[KEY_PASSPHRASE_CAPITALIZE] = options.capitalize
            prefs[KEY_PASSPHRASE_INCLUDE_NUMBER] = options.includeNumber
        }
    }

    override suspend fun resetToDefaults() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }
}

