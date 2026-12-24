package com.soloprono.motorsonar.data

import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Manages the app's 20 natively localized languages backed by res/values-xx/strings.xml.
 * Switching languages updates UI strings instantaneously offline without network calls.
 */
object TranslationManager {
    private const val PREFS_NAME = "motosonar_translations"
    private const val KEY_SELECTED_LANG = "selected_lang"

    private val _selectedLanguage = MutableStateFlow("en")
    val selectedLanguage: StateFlow<String> = _selectedLanguage

    private val _isTranslating = MutableStateFlow(false)
    val isTranslating: StateFlow<Boolean> = _isTranslating

    // 20 fully localized languages matching res/values-xx resource folders
    val languages = listOf(
        "en" to "English",
        "ar" to "العربية (Arabic)",
        "de" to "Deutsch (German)",
        "es" to "Español (Spanish)",
        "fr" to "Français (French)",
        "hi" to "हिन्दी (Hindi)",
        "id" to "Bahasa Indonesia",
        "it" to "Italiano (Italian)",
        "ja" to "日本語 (Japanese)",
        "ko" to "한국어 (Korean)",
        "nl" to "Nederlands (Dutch)",
        "pl" to "Polski (Polish)",
        "pt" to "Português (Portuguese)",
        "ru" to "Русский (Russian)",
        "sv" to "Svenska (Swedish)",
        "th" to "ไทย (Thai)",
        "tr" to "Türkçe (Turkish)",
        "uk" to "Українська (Ukrainian)",
        "vi" to "Tiếng Việt (Vietnamese)",
        "zh" to "中文 (Chinese)"
    )

    private val supportedCodes: Set<String> = languages.map { it.first }.toSet()

    fun initialize(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SELECTED_LANG, null)
        val initial = if (saved != null && saved in supportedCodes) {
            saved
        } else {
            val deviceLang = Locale.getDefault().language.lowercase(Locale.ROOT)
            if (deviceLang in supportedCodes) deviceLang else "en"
        }
        _selectedLanguage.value = initial
    }

    fun setLanguage(context: Context, langCode: String) {
        val normalized = if (langCode in supportedCodes) langCode else "en"
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SELECTED_LANG, normalized).apply()
        _selectedLanguage.value = normalized
    }

    fun getLocalizedContext(context: Context, langCode: String = _selectedLanguage.value): Context {
        val locale = Locale.forLanguageTag(langCode)
        val config = Configuration(context.resources.configuration).apply {
            setLocale(locale)
        }
        return context.createConfigurationContext(config)
    }

    fun getString(context: Context, resId: Int, vararg formatArgs: Any): String {
        return try {
            val localized = getLocalizedContext(context)
            if (formatArgs.isNotEmpty()) {
                localized.resources.getString(resId, *formatArgs)
            } else {
                localized.resources.getString(resId)
            }
        } catch (_: Exception) {
            if (formatArgs.isNotEmpty()) {
                context.getString(resId, *formatArgs)
            } else {
                context.getString(resId)
            }
        }
    }

    suspend fun translateAppUI(context: Context, langCode: String, onComplete: () -> Unit = {}) {
        // All 20 supported languages are bundled natively in res/values-xx/strings.xml
        setLanguage(context, langCode)
        onComplete()
    }
}
