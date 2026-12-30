// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
class SettingsLocaleHelperTest {
    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = RuntimeEnvironment.getApplication()
        appContext.prefs().edit(commit = true) {
            remove(SettingsLocaleHelper.PREF_SETTINGS_UI_LANGUAGE)
        }
    }

    @Test
    fun defaultsToVietnameseEvenWhenOsLocaleIsEnglish() {
        val originalDefault = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals(
                SettingsLocaleHelper.LANG_VI,
                SettingsLocaleHelper.getLanguage(appContext.prefs()),
            )
            val enUsBase = appContext.createConfigurationContext(
                Configuration(appContext.resources.configuration).apply { setLocale(Locale.US) }
            )
            val wrapped = SettingsLocaleHelper.wrapContext(enUsBase)
            assertEquals("Cài đặt KeyVN", wrapped.getString(R.string.ime_settings))
            assertEquals("Gõ tiếng Việt & AI", wrapped.getString(R.string.settings_group_vietnamese_ai))
        } finally {
            Locale.setDefault(originalDefault)
        }
    }

    @Test
    fun togglesBetweenVietnameseAndEnglishAndPersistsState() {
        val prefs = appContext.prefs()
        assertEquals(SettingsLocaleHelper.LANG_VI, SettingsLocaleHelper.getLanguage(prefs))

        // Switch to English
        assertEquals(
            SettingsLocaleHelper.LANG_EN,
            SettingsLocaleHelper.setLanguage(prefs, SettingsLocaleHelper.LANG_EN),
        )
        assertEquals(SettingsLocaleHelper.LANG_EN, SettingsLocaleHelper.getLanguage(prefs))
        val enCtx = SettingsLocaleHelper.wrapActivityContext(appContext, SettingsLocaleHelper.getLanguage(prefs))
        assertEquals("KeyVN Settings", enCtx.getString(R.string.ime_settings))
        assertEquals("Vietnamese Typing & AI", enCtx.getString(R.string.settings_group_vietnamese_ai))
        assertFalse(enCtx.getString(R.string.ime_settings).contains("HeliBoard", ignoreCase = true))

        // Switch back to Vietnamese
        assertEquals(
            SettingsLocaleHelper.LANG_VI,
            SettingsLocaleHelper.setLanguage(prefs, SettingsLocaleHelper.LANG_VI),
        )
        assertEquals(SettingsLocaleHelper.LANG_VI, SettingsLocaleHelper.getLanguage(prefs))
        val viCtx = SettingsLocaleHelper.wrapActivityContext(appContext, SettingsLocaleHelper.getLanguage(prefs))
        assertEquals("Cài đặt KeyVN", viCtx.getString(R.string.ime_settings))
        assertEquals("Gõ tiếng Việt & AI", viCtx.getString(R.string.settings_group_vietnamese_ai))
    }

    @Test
    fun regionalEnglishResourcesNeverShowHeliBoardSettings() {
        val locales = listOf(
            Locale.US,
            Locale.UK,
            Locale.CANADA,
            Locale.forLanguageTag("en-AU"),
            Locale.forLanguageTag("en-IN"),
        )
        locales.forEach { locale ->
            val regional = appContext.createConfigurationContext(
                Configuration(appContext.resources.configuration).apply { setLocale(locale) }
            )
            val title = regional.getString(R.string.ime_settings)
            assertEquals("KeyVN Settings", title, "Unexpected ime_settings for $locale")
            assertFalse(title.contains("HeliBoard", ignoreCase = true))
        }
    }

    @Test
    fun normalizeLanguageHandlesEdgeCasesSafely() {
        assertEquals(SettingsLocaleHelper.LANG_VI, SettingsLocaleHelper.normalizeLanguage(null))
        assertEquals(SettingsLocaleHelper.LANG_VI, SettingsLocaleHelper.normalizeLanguage(""))
        assertEquals(SettingsLocaleHelper.LANG_VI, SettingsLocaleHelper.normalizeLanguage("vi"))
        assertEquals(SettingsLocaleHelper.LANG_VI, SettingsLocaleHelper.normalizeLanguage("vi-VN"))
        assertEquals(SettingsLocaleHelper.LANG_VI, SettingsLocaleHelper.normalizeLanguage("fr"))
        assertEquals(SettingsLocaleHelper.LANG_EN, SettingsLocaleHelper.normalizeLanguage("en"))
        assertEquals(SettingsLocaleHelper.LANG_EN, SettingsLocaleHelper.normalizeLanguage("EN-GB"))
        assertEquals(SettingsLocaleHelper.LANG_EN, SettingsLocaleHelper.normalizeLanguage("en_US"))
    }
}
