package com.smsantispamid.utils

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * In-app language switcher powered by AndroidX AppCompatDelegate.setApplicationLocales().
 * Supports English ("en"), Indonesian ("in"), Russian ("ru"), Malay ("ms"), and Arabic ("ar", RTL).
 */
object LocaleHelper {

    val SUPPORTED_LANGUAGES = listOf("en", "in", "ru", "ms", "ar")

    fun applyLocale(languageTag: String) {
        val normalized = if (languageTag in SUPPORTED_LANGUAGES) languageTag else "en"
        val locales = LocaleListCompat.forLanguageTags(normalized)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun getCurrentLanguageTag(): String {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        if (!appLocales.isEmpty) {
            val tag = appLocales[0]?.language ?: "en"
            // Android normalizes legacy "id" <-> "in"
            return if (tag == "id") "in" else tag
        }
        val sysLang = Locale.getDefault().language
        return if (sysLang == "id") "in" else if (sysLang in SUPPORTED_LANGUAGES) sysLang else "en"
    }
}
