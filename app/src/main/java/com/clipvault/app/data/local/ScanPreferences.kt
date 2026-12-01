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
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persisted preferences controlling offline OCR scanning and home screen quick access.
 */
data class ScanSettings(
    val ocrLanguage: String = defaultOcrLanguage(),
    val enhanceContrast: Boolean = true,
    val copyOcrResultAutomatically: Boolean = false,
    val widgetClipCount: Int = DEFAULT_WIDGET_CLIP_COUNT,
    val widgetIncludeFavorites: Boolean = false,
    val widgetShowText: Boolean = true,
) {
    companion object {
        const val DEFAULT_WIDGET_CLIP_COUNT = 5

        fun defaultOcrLanguage(): String {
            val lang = Locale.getDefault().language.lowercase(Locale.ROOT)
            return if (lang == "hi") "eng+hin" else "eng"
        }
    }
}

/**
 * Contract for accessing and updating scan and quick access settings.
 */
interface ScanPreferences {
    val scanSettingsFlow: Flow<ScanSettings>

    suspend fun setOcrLanguage(language: String)
    suspend fun setEnhanceContrast(enhance: Boolean)
    suspend fun setCopyOcrResultAutomatically(autoCopy: Boolean)
    suspend fun setWidgetClipCount(count: Int)
    suspend fun setWidgetIncludeFavorites(include: Boolean)
    suspend fun setWidgetShowText(show: Boolean)
}

private val Context.scanPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clipvault_scan_preferences",
)

/**
 * Jetpack DataStore implementation of [ScanPreferences].
 */
@Singleton
class ScanPreferencesDataStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) : ScanPreferences {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.scanPreferencesDataStore)

    override val scanSettingsFlow: Flow<ScanSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val defaultLang = ScanSettings.defaultOcrLanguage()
            ScanSettings(
                ocrLanguage = prefs[KEY_OCR_LANGUAGE] ?: defaultLang,
                enhanceContrast = prefs[KEY_ENHANCE_CONTRAST] ?: true,
                copyOcrResultAutomatically = prefs[KEY_AUTO_COPY_OCR] ?: false,
                widgetClipCount = prefs[KEY_WIDGET_CLIP_COUNT] ?: ScanSettings.DEFAULT_WIDGET_CLIP_COUNT,
                widgetIncludeFavorites = prefs[KEY_WIDGET_INCLUDE_FAVORITES] ?: false,
                widgetShowText = prefs[KEY_WIDGET_SHOW_TEXT] ?: true,
            )
        }

    override suspend fun setOcrLanguage(language: String) {
        dataStore.edit { prefs -> prefs[KEY_OCR_LANGUAGE] = language }
    }

    override suspend fun setEnhanceContrast(enhance: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_ENHANCE_CONTRAST] = enhance }
    }

    override suspend fun setCopyOcrResultAutomatically(autoCopy: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_AUTO_COPY_OCR] = autoCopy }
    }

    override suspend fun setWidgetClipCount(count: Int) {
        val validCount = when (count) {
            3, 8 -> count
            else -> 5
        }
        dataStore.edit { prefs -> prefs[KEY_WIDGET_CLIP_COUNT] = validCount }
    }

    override suspend fun setWidgetIncludeFavorites(include: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_WIDGET_INCLUDE_FAVORITES] = include }
    }

    override suspend fun setWidgetShowText(show: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_WIDGET_SHOW_TEXT] = show }
    }

    companion object {
        val KEY_OCR_LANGUAGE = stringPreferencesKey("scan_ocr_language")
        val KEY_ENHANCE_CONTRAST = booleanPreferencesKey("scan_enhance_contrast")
        val KEY_AUTO_COPY_OCR = booleanPreferencesKey("scan_auto_copy_ocr")
        val KEY_WIDGET_CLIP_COUNT = intPreferencesKey("widget_clip_count")
        val KEY_WIDGET_INCLUDE_FAVORITES = booleanPreferencesKey("widget_include_favorites")
        val KEY_WIDGET_SHOW_TEXT = booleanPreferencesKey("widget_show_text")
    }
}

