// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.SharedPreferences
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings
import kotlin.math.abs
import kotlin.math.roundToInt

enum class KeyShapePreset(val themeStyle: String, val keyBorders: Boolean) {
    CLASSIC(KeyboardTheme.STYLE_MATERIAL, true),
    ROUNDED(KeyboardTheme.STYLE_ROUNDED, true),
    BORDERLESS(KeyboardTheme.STYLE_MATERIAL, false);

    companion object {
        fun fromPreferences(style: String?, borders: Boolean): KeyShapePreset = when {
            !borders -> BORDERLESS
            style == KeyboardTheme.STYLE_ROUNDED -> ROUNDED
            else -> CLASSIC
        }
    }
}

/**
 * Immutable draft snapshot for the Keyboard Live Preview tuning screen.
 * Mutating this draft never touches SharedPreferences until [saveToPreferences] is called.
 */
data class KeyboardPreviewDraft(
    val heightScale: Float,
    val bottomPaddingScale: Float,
    val keyGapScale: Float,
    val fontScale: Float,
    val keyShape: KeyShapePreset,
) {
    val heightPercent: Int get() = (heightScale * 100f).roundToInt()
    val bottomPaddingPercent: Int get() = (bottomPaddingScale * 100f).roundToInt()
    val keyGapPercent: Int get() = (keyGapScale * 100f).roundToInt()
    val fontScalePercent: Int get() = (fontScale * 100f).roundToInt()

    /** Approximate portrait keyboard height in dp (baseline 240dp at 100%). */
    val estimatedHeightDp: Int get() = (BASE_KEYBOARD_HEIGHT_DP * heightScale).roundToInt()

    /** Approximate portrait bottom padding inset in dp (baseline 12dp at 100%). */
    val estimatedBottomPaddingDp: Int get() = (BASE_BOTTOM_PADDING_DP * bottomPaddingScale).roundToInt()

    fun isSameAs(other: KeyboardPreviewDraft): Boolean =
        abs(heightScale - other.heightScale) < EPSILON &&
            abs(bottomPaddingScale - other.bottomPaddingScale) < EPSILON &&
            abs(keyGapScale - other.keyGapScale) < EPSILON &&
            abs(fontScale - other.fontScale) < EPSILON &&
            keyShape == other.keyShape

    companion object {
        const val MIN_HEIGHT_SCALE = 0.50f
        const val MAX_HEIGHT_SCALE = 1.50f
        const val MIN_BOTTOM_PADDING_SCALE = 0.0f
        const val MAX_BOTTOM_PADDING_SCALE = 5.0f
        const val MIN_KEY_GAP_SCALE = 0.50f
        const val MAX_KEY_GAP_SCALE = 2.50f
        const val MIN_FONT_SCALE = 0.70f
        const val MAX_FONT_SCALE = 1.40f

        private const val BASE_KEYBOARD_HEIGHT_DP = 240f
        private const val BASE_BOTTOM_PADDING_DP = 12f
        private const val EPSILON = 0.005f

        val PORTRAIT_HEIGHT_KEY: String = createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, 0, 2)
        val PORTRAIT_BOTTOM_PADDING_KEY: String = createPrefKeyForBooleanSettings(Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX, 0, 2)
        val PORTRAIT_KEY_GAP_KEY: String = createPrefKeyForBooleanSettings(Settings.PREF_KEY_GAP_SCALE_PREFIX, 0, 2)

        fun defaults(): KeyboardPreviewDraft = KeyboardPreviewDraft(
            heightScale = Defaults.PREF_KEYBOARD_HEIGHT_SCALE[0],
            bottomPaddingScale = Defaults.PREF_BOTTOM_PADDING_SCALE[0],
            keyGapScale = Defaults.PREF_KEY_GAP_SCALE[0],
            fontScale = Defaults.PREF_FONT_SCALE,
            keyShape = KeyShapePreset.fromPreferences(Defaults.PREF_THEME_STYLE, Defaults.PREF_THEME_KEY_BORDERS),
        )

        fun fromPreferences(prefs: SharedPreferences): KeyboardPreviewDraft {
            val height = Settings.readHeightScale(prefs, false, false)
                .coerceIn(MIN_HEIGHT_SCALE, MAX_HEIGHT_SCALE)
            val bottom = Settings.readBottomPaddingScale(prefs, false, false)
                .coerceIn(MIN_BOTTOM_PADDING_SCALE, MAX_BOTTOM_PADDING_SCALE)
            val gap = Settings.readKeyGapScale(prefs, false, false)
                .coerceIn(MIN_KEY_GAP_SCALE, MAX_KEY_GAP_SCALE)
            val font = prefs.getFloat(Settings.PREF_FONT_SCALE, Defaults.PREF_FONT_SCALE)
                .coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
            val style = prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE)
            val borders = prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)
            return KeyboardPreviewDraft(
                heightScale = height,
                bottomPaddingScale = bottom,
                keyGapScale = gap,
                fontScale = font,
                keyShape = KeyShapePreset.fromPreferences(style, borders),
            )
        }
    }

    fun saveToPreferences(prefs: SharedPreferences) {
        prefs.edit {
            putOrRemoveFloat(PORTRAIT_HEIGHT_KEY, heightScale, Defaults.PREF_KEYBOARD_HEIGHT_SCALE[0])
            putOrRemoveFloat(PORTRAIT_BOTTOM_PADDING_KEY, bottomPaddingScale, Defaults.PREF_BOTTOM_PADDING_SCALE[0])
            putOrRemoveFloat(PORTRAIT_KEY_GAP_KEY, keyGapScale, Defaults.PREF_KEY_GAP_SCALE[0])
            putOrRemoveFloat(Settings.PREF_FONT_SCALE, fontScale, Defaults.PREF_FONT_SCALE)
            putString(Settings.PREF_THEME_STYLE, keyShape.themeStyle)
            putBoolean(Settings.PREF_THEME_KEY_BORDERS, keyShape.keyBorders)
        }
    }
}

private fun SharedPreferences.Editor.putOrRemoveFloat(key: String, value: Float, defaultValue: Float) {
    if (abs(value - defaultValue) < 0.005f) {
        remove(key)
    } else {
        putFloat(key, value)
    }
}
