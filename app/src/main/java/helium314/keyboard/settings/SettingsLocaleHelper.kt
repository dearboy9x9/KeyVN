// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import java.util.Locale

/**
 * Manages the Settings UI display language independently of the Android OS locale.
 * Defaults to Vietnamese ("vi") so KeyVN Settings opens in Vietnamese even on English-OS devices,
 * while allowing instant runtime toggling between Vietnamese ("vi") and English ("en").
 */
object SettingsLocaleHelper {
    const val PREF_SETTINGS_UI_LANGUAGE = Settings.PREF_SETTINGS_UI_LANGUAGE
    const val LANG_VI = "vi"
    const val LANG_EN = "en"
    const val DEFAULT_LANGUAGE = LANG_VI

    fun normalizeLanguage(code: String?): String {
        val trimmed = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return if (trimmed == LANG_EN || trimmed.startsWith("en-") || trimmed.startsWith("en_")) {
            LANG_EN
        } else {
            LANG_VI
        }
    }

    fun getLanguage(prefs: SharedPreferences): String =
        normalizeLanguage(prefs.getString(PREF_SETTINGS_UI_LANGUAGE, DEFAULT_LANGUAGE))

    fun setLanguage(prefs: SharedPreferences, languageCode: String): String {
        val normalized = normalizeLanguage(languageCode)
        prefs.edit(commit = true) {
            putString(PREF_SETTINGS_UI_LANGUAGE, normalized)
        }
        return normalized
    }

    fun toLocale(languageCode: String): Locale = when (normalizeLanguage(languageCode)) {
        LANG_EN -> Locale.US
        else -> Locale.forLanguageTag("vi-VN")
    }

    fun createLocalizedConfiguration(baseConfig: Configuration, languageCode: String): Configuration {
        val locale = toLocale(languageCode)
        return Configuration(baseConfig).apply {
            setLocale(locale)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                setLocales(LocaleList(locale))
            }
        }
    }

    /**
     * Wraps a base Context (e.g. inside Activity.attachBaseContext) with the selected Settings UI locale.
     */
    fun wrapContext(base: Context, languageCode: String? = null): Context {
        val lang = languageCode?.let(::normalizeLanguage)
            ?: runCatching { getLanguage(base.prefs()) }.getOrDefault(DEFAULT_LANGUAGE)
        val config = createLocalizedConfiguration(base.resources.configuration, lang)
        return base.createConfigurationContext(config)
    }

    /**
     * Wraps an Activity context so that:
     * - [getResources] / [getAssets] / [getString] resolve strings in [languageCode], AND
     * - [Context.getActivity] still walks [ContextWrapper.getBaseContext] to reach the host Activity.
     */
    fun wrapActivityContext(activityContext: Context, languageCode: String): Context {
        val normalized = normalizeLanguage(languageCode)
        val config = createLocalizedConfiguration(activityContext.resources.configuration, normalized)
        val localized = activityContext.createConfigurationContext(config)
        return LocalizedActivityContext(activityContext, localized)
    }

    private class LocalizedActivityContext(
        base: Context,
        private val localizedContext: Context,
    ) : ContextWrapper(base) {
        override fun getResources(): Resources = localizedContext.resources
        override fun getAssets(): AssetManager = localizedContext.assets
    }
}
