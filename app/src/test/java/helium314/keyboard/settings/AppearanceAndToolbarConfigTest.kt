// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.defaultPinnedToolbarPref
import helium314.keyboard.latin.utils.defaultToolbarPref
import helium314.keyboard.latin.utils.getCodeForToolbarKey
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.upgradeToolbarPrefs
import helium314.keyboard.settings.screens.buildAppearanceScreenItems
import helium314.keyboard.settings.screens.createAppearanceSettings
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class AppearanceAndToolbarConfigTest {
    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = RuntimeEnvironment.getApplication()
        appContext.prefs().edit(commit = true) {
            remove(Settings.PREF_TOOLBAR_KEYS)
            remove(Settings.PREF_PINNED_TOOLBAR_KEYS)
            remove(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS)
        }
    }

    @Test
    fun appearanceScreenRemovesMiscellaneousAndKeepsOnlyThemeEssentials() {
        val itemsWithDayNight = buildAppearanceScreenItems(
            dayNightMode = true,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        ).filterNotNull()

        assertEquals(
            listOf(
                R.string.settings_screen_theme,
                Settings.PREF_THEME_DAY_NIGHT,
                Settings.PREF_THEME_COLORS,
                Settings.PREF_THEME_COLORS_NIGHT,
                Settings.PREF_NAVBAR_COLOR,
                SettingsWithoutKey.BACKGROUND_IMAGE,
                SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
            ),
            itemsWithDayNight,
        )

        val forbiddenKeys = listOf<Any>(
            R.string.settings_category_miscellaneous,
            Settings.PREF_ENABLE_SPLIT_KEYBOARD,
            Settings.PREF_SPLIT_SPACER_SCALE_PREFIX,
            Settings.PREF_SIDE_PADDING_SCALE_PREFIX,
            Settings.PREF_SPACE_BAR_TEXT,
            SettingsWithoutKey.CUSTOM_FONT,
            Settings.PREF_HINT_FONT_SCALE,
            SettingsWithoutKey.CUSTOM_EMOJI_FONT,
            Settings.PREF_EMOJI_FONT_SCALE,
            Settings.PREF_EMOJI_KEY_FIT,
            Settings.PREF_EMOJI_SKIN_TONE,
            Settings.PREF_THEME_STYLE,
            Settings.PREF_ICON_STYLE,
            Settings.PREF_THEME_KEY_BORDERS,
        )
        forbiddenKeys.forEach { removed ->
            assertFalse(removed in itemsWithDayNight, "Expected $removed to be removed from AppearanceScreen")
        }

        val itemsFixedTheme = buildAppearanceScreenItems(
            dayNightMode = false,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        ).filterNotNull()
        assertFalse(Settings.PREF_THEME_COLORS_NIGHT in itemsFixedTheme)
        assertTrue(Settings.PREF_THEME_COLORS in itemsFixedTheme)
    }

    @Test
    fun navbarColorSettingHasDedicatedSummaryInVietnameseAndEnglish() {
        val viCtx = SettingsLocaleHelper.wrapActivityContext(appContext, SettingsLocaleHelper.LANG_VI)
        val viSettings = createAppearanceSettings(viCtx).associateBy { it.key }
        val viNavbar = assertNotNull(viSettings[Settings.PREF_NAVBAR_COLOR])
        val viDayNight = assertNotNull(viSettings[Settings.PREF_THEME_DAY_NIGHT])
        assertEquals("Khớp màu thanh điều hướng với màu nền bàn phím", viNavbar.description)
        assertNotEquals(viDayNight.description, viNavbar.description)

        val enCtx = SettingsLocaleHelper.wrapActivityContext(appContext, SettingsLocaleHelper.LANG_EN)
        val enSettings = createAppearanceSettings(enCtx).associateBy { it.key }
        val enNavbar = assertNotNull(enSettings[Settings.PREF_NAVBAR_COLOR])
        val enDayNight = assertNotNull(enSettings[Settings.PREF_THEME_DAY_NIGHT])
        assertEquals("Match navigation bar color to the keyboard background", enNavbar.description)
        assertNotEquals(enDayNight.description, enNavbar.description)
    }

    @Test
    fun quickShortcutIsPlacedAdjacentToAiProofreadOnDefaultAndPinnedToolbars() {
        val prefs = appContext.prefs()
        val enabledToolbar = getEnabledToolbarKeys(prefs)
        val aiIndex = enabledToolbar.indexOf(ToolbarKey.AI_PROOFREAD)
        val quickIndex = enabledToolbar.indexOf(ToolbarKey.QUICK_SHORTCUT)
        assertTrue(aiIndex >= 0, "AI_PROOFREAD must exist on default toolbar")
        assertEquals(aiIndex + 1, quickIndex, "QUICK_SHORTCUT must be immediately next to AI_PROOFREAD on default toolbar")

        val pinnedToolbar = getPinnedToolbarKeys(prefs)
        val pinnedAiIndex = pinnedToolbar.indexOf(ToolbarKey.AI_PROOFREAD)
        val pinnedQuickIndex = pinnedToolbar.indexOf(ToolbarKey.QUICK_SHORTCUT)
        assertTrue(pinnedAiIndex >= 0, "AI_PROOFREAD must exist on default pinned toolbar")
        assertEquals(pinnedAiIndex + 1, pinnedQuickIndex, "QUICK_SHORTCUT must be immediately next to AI_PROOFREAD on pinned toolbar")

        assertEquals(KeyCode.QUICK_SHORTCUT, getCodeForToolbarKey(ToolbarKey.QUICK_SHORTCUT))
        assertTrue(KeyCode.isIsBlockedWhenLocked(KeyCode.QUICK_SHORTCUT))

        // Verify icon loads in KeyboardIconsSet
        KeyboardIconsSet.needsReload = true
        KeyboardIconsSet.instance.loadIcons(appContext)
        assertNotNull(KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.QUICK_SHORTCUT.name))

        // Verify localized labels
        val viCtx = SettingsLocaleHelper.wrapActivityContext(appContext, SettingsLocaleHelper.LANG_VI)
        val enCtx = SettingsLocaleHelper.wrapActivityContext(appContext, SettingsLocaleHelper.LANG_EN)
        assertEquals("Gõ tắt nhanh", viCtx.getString(R.string.quick_shortcut))
        assertEquals("Quick shortcut", enCtx.getString(R.string.quick_shortcut))
    }

    @Test
    fun upgradeToolbarPrefsInsertsQuickShortcutNextToAiForExistingUsers() {
        val prefs = appContext.prefs()
        val legacyToolbar = defaultToolbarPref
            .split(Separators.ENTRY)
            .filterNot { it.startsWith(ToolbarKey.QUICK_SHORTCUT.name + Separators.KV) }
            .joinToString(Separators.ENTRY)
        val legacyPinned = defaultPinnedToolbarPref
            .split(Separators.ENTRY)
            .filterNot { it.startsWith(ToolbarKey.QUICK_SHORTCUT.name + Separators.KV) }
            .joinToString(Separators.ENTRY)

        prefs.edit(commit = true) {
            putString(Settings.PREF_TOOLBAR_KEYS, legacyToolbar)
            putString(Settings.PREF_PINNED_TOOLBAR_KEYS, legacyPinned)
        }

        upgradeToolbarPrefs(prefs)

        val upgradedToolbar = getEnabledToolbarKeys(prefs)
        val upgradedPinned = getPinnedToolbarKeys(prefs)
        assertEquals(
            upgradedToolbar.indexOf(ToolbarKey.AI_PROOFREAD) + 1,
            upgradedToolbar.indexOf(ToolbarKey.QUICK_SHORTCUT),
        )
        assertEquals(
            upgradedPinned.indexOf(ToolbarKey.AI_PROOFREAD) + 1,
            upgradedPinned.indexOf(ToolbarKey.QUICK_SHORTCUT),
        )
    }
}
