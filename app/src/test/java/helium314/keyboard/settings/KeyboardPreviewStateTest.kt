// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.SharedPreferences
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.settings.screens.KeyShapePreset
import helium314.keyboard.settings.screens.KeyboardPreviewDraft
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeyboardPreviewStateTest {
    private lateinit var prefs: InMemorySharedPreferences

    @Before
    fun setUp() {
        prefs = InMemorySharedPreferences()
    }

    @Test
    fun defaultsLoadAccuratelyWhenPreferencesAreEmpty() {
        val draft = KeyboardPreviewDraft.fromPreferences(prefs)
        assertTrue(draft.isSameAs(KeyboardPreviewDraft.defaults()))
        assertEquals(100, draft.heightPercent)
        assertEquals(100, draft.bottomPaddingPercent)
        assertEquals(100, draft.keyGapPercent)
        assertEquals(100, draft.fontScalePercent)
        assertEquals(240, draft.estimatedHeightDp)
        assertEquals(12, draft.estimatedBottomPaddingDp)
        assertEquals(KeyShapePreset.CLASSIC, draft.keyShape)
    }

    @Test
    fun modifyingDraftDoesNotMutateSharedPreferencesUntilSave() {
        val initial = KeyboardPreviewDraft.fromPreferences(prefs)
        val edited = initial.copy(
            heightScale = 1.25f,
            bottomPaddingScale = 2.0f,
            keyGapScale = 1.5f,
            fontScale = 1.15f,
            keyShape = KeyShapePreset.ROUNDED,
        )

        // Simulating Cancel / Back: reload directly from prefs without calling saveToPreferences
        val afterCancel = KeyboardPreviewDraft.fromPreferences(prefs)
        assertTrue(afterCancel.isSameAs(initial))
        assertFalse(afterCancel.isSameAs(edited))
        assertFalse(prefs.contains(KeyboardPreviewDraft.PORTRAIT_HEIGHT_KEY))
        assertFalse(prefs.contains(KeyboardPreviewDraft.PORTRAIT_BOTTOM_PADDING_KEY))
    }

    @Test
    fun savePersistsNonDefaultValuesAndResetClearsBackToDefaults() {
        val custom = KeyboardPreviewDraft(
            heightScale = 1.20f,
            bottomPaddingScale = 2.50f,
            keyGapScale = 1.30f,
            fontScale = 1.10f,
            keyShape = KeyShapePreset.BORDERLESS,
        )
        custom.saveToPreferences(prefs)

        val reloaded = KeyboardPreviewDraft.fromPreferences(prefs)
        assertTrue(reloaded.isSameAs(custom))
        assertEquals(120, reloaded.heightPercent)
        assertEquals(250, reloaded.bottomPaddingPercent)
        assertEquals(288, reloaded.estimatedHeightDp)
        assertEquals(30, reloaded.estimatedBottomPaddingDp)
        assertEquals(KeyboardTheme.STYLE_MATERIAL, prefs.getString(Settings.PREF_THEME_STYLE, null))
        assertFalse(prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, true))

        // Reset to defaults and save
        val resetDraft = KeyboardPreviewDraft.defaults()
        resetDraft.saveToPreferences(prefs)

        assertFalse(prefs.contains(KeyboardPreviewDraft.PORTRAIT_HEIGHT_KEY))
        assertFalse(prefs.contains(KeyboardPreviewDraft.PORTRAIT_BOTTOM_PADDING_KEY))
        assertFalse(prefs.contains(KeyboardPreviewDraft.PORTRAIT_KEY_GAP_KEY))
        assertFalse(prefs.contains(Settings.PREF_FONT_SCALE))
        assertTrue(KeyboardPreviewDraft.fromPreferences(prefs).isSameAs(KeyboardPreviewDraft.defaults()))
    }

    @Test
    fun roundedPresetPersistsRoundedThemeStyleWithKeyBorders() {
        val rounded = KeyboardPreviewDraft.defaults().copy(keyShape = KeyShapePreset.ROUNDED)
        rounded.saveToPreferences(prefs)

        assertEquals(KeyboardTheme.STYLE_ROUNDED, prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE))
        assertTrue(prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, false))
        assertEquals(KeyShapePreset.ROUNDED, KeyboardPreviewDraft.fromPreferences(prefs).keyShape)
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) { pending.remove(key); removals.add(key) } }
            override fun clear() = apply { clearAll = true; pending.clear(); removals.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                data.putAll(pending)
            }
        }
    }
}
