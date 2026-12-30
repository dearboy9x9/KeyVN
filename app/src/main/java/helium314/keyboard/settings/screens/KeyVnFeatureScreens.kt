// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.TranslateHelper
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.defaultToolbarPref
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsLocaleHelper
import helium314.keyboard.settings.ui.KeyVnCard
import helium314.keyboard.settings.ui.KeyVnCardDivider
import helium314.keyboard.settings.ui.KeyVnDesign
import helium314.keyboard.settings.ui.KeyVnOptionChip
import helium314.keyboard.settings.ui.KeyVnSecondaryButton
import helium314.keyboard.settings.ui.KeyVnSectionHeader
import helium314.keyboard.settings.ui.KeyVnSettingsRow
import helium314.keyboard.settings.ui.KeyVnSwitchRow
import helium314.keyboard.viettelex.VietTelexSettings

@Composable
fun VietnameseTypingScreen(
    onClickBack: () -> Unit,
    onClickLanguages: () -> Unit,
) {
    val ctx = LocalContext.current
    val settingsActivity = ctx.getActivity() as? SettingsActivity
    val b = settingsActivity?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0) Log.v("KeyVN", "recompose")
    val uiLanguage = settingsActivity?.uiLanguageFlow?.collectAsState()?.value
        ?: SettingsLocaleHelper.getLanguage(ctx.prefs())
    val displayLocale = SettingsLocaleHelper.toLocale(uiLanguage)
    val enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
    val languagesSummary = enabledSubtypes.joinToString(", ") { it.displayName(displayLocale) }
        .ifBlank { stringResource(R.string.settings_item_telex_summary_fallback) }

    val items = listOf(
        R.string.settings_category_vietnamese_telex,
        VietTelexSettings.PREF_FREE_MARKING,
        VietTelexSettings.PREF_SIMPLE_TELEX,
        VietTelexSettings.PREF_CONTEXTUAL_ENGLISH,
        VietTelexSettings.PREF_AUTO_FIX_ADJACENT,
        VietTelexSettings.PREF_VIET_TELEX_SLIP_FIX,
        VietTelexSettings.PREF_VIET_SLIP_IGNORED_WORDS,
        VietTelexSettings.PREF_AUTO_RESTORE,
        VietTelexSettings.PREF_LIVE_SPELL_CHECK,
        VietTelexSettings.PREF_RE_EDIT_WORDS,
    )

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_vietnamese_typing),
        settings = emptyList(),
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
            ) {
                Column(modifier = Modifier.padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space12)) {
                    KeyVnCard {
                        KeyVnSettingsRow(
                            title = stringResource(R.string.settings_link_languages_title),
                            subtitle = languagesSummary,
                            iconRes = R.drawable.ic_settings_languages,
                            onClick = onClickLanguages,
                            trailing = { NextScreenIcon() },
                        )
                    }
                }
                RenderPreferenceKeyList(items)
                Spacer(Modifier.height(KeyVnDesign.Space16))
            }
        }
    }
}

@Composable
fun TranslateSettingsScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0) Log.v("KeyVN", "recompose")

    var showOnToolbar by remember {
        mutableStateOf(ToolbarKey.TRANSLATE in getEnabledToolbarKeys(prefs))
    }
    var pinnedOnBar by remember {
        mutableStateOf(ToolbarKey.TRANSLATE in getPinnedToolbarKeys(prefs))
    }
    var langPair by remember {
        mutableStateOf(TranslateHelper.loadLanguagePair(prefs))
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_translate),
        settings = emptyList(),
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space12),
                verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
            ) {
                KeyVnCard {
                    KeyVnSwitchRow(
                        title = stringResource(R.string.translate_settings_show_toolbar_title),
                        subtitle = stringResource(R.string.translate_settings_show_toolbar_summary),
                        iconRes = R.drawable.ic_translate,
                        checked = showOnToolbar,
                        onCheckedChange = { enabled ->
                            showOnToolbar = enabled
                            setToolbarKeyEnabled(prefs, ToolbarKey.TRANSLATE, enabled)
                            if (enabled && Settings.readToolbarMode(prefs) == ToolbarMode.HIDDEN) {
                                prefs.edit { putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name) }
                            }
                            if (!enabled && pinnedOnBar) {
                                pinnedOnBar = false
                                removePinnedKey(prefs, ToolbarKey.TRANSLATE)
                            }
                            KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        },
                    )
                    KeyVnCardDivider()
                    KeyVnSwitchRow(
                        title = stringResource(R.string.translate_settings_pin_toolbar_title),
                        subtitle = stringResource(R.string.translate_settings_pin_toolbar_summary),
                        checked = pinnedOnBar,
                        onCheckedChange = { pinned ->
                            pinnedOnBar = pinned
                            if (pinned) {
                                if (!showOnToolbar) {
                                    showOnToolbar = true
                                    setToolbarKeyEnabled(prefs, ToolbarKey.TRANSLATE, true)
                                }
                                if (Settings.readToolbarMode(prefs) == ToolbarMode.HIDDEN) {
                                    prefs.edit { putString(Settings.PREF_TOOLBAR_MODE, ToolbarMode.EXPANDABLE.name) }
                                }
                                addPinnedKey(prefs, ToolbarKey.TRANSLATE)
                            } else {
                                removePinnedKey(prefs, ToolbarKey.TRANSLATE)
                            }
                            KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        },
                    )
                }

                KeyVnSectionHeader(stringResource(R.string.translate_settings_default_pair_section))
                TranslateLanguagePairCard(
                    pair = langPair,
                    onUpdatePair = { updated ->
                        langPair = updated
                        TranslateHelper.saveLanguagePair(prefs, updated)
                    },
                )

                KeyVnCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(KeyVnDesign.Space12),
                        verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
                    ) {
                        Text(
                            text = stringResource(R.string.translate_settings_guide_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.translate_settings_guide_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(KeyVnDesign.Space16))
            }
        }
    }
}

@Composable
private fun TranslateLanguagePairCard(
    pair: TranslateHelper.LanguagePair,
    onUpdatePair: (TranslateHelper.LanguagePair) -> Unit,
) {
    val languages = TranslateHelper.TranslateLanguage.entries
    KeyVnCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KeyVnDesign.Space8),
            verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8)) {
                Text(
                    text = stringResource(R.string.translate_settings_source_label),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
                ) {
                    languages.forEach { lang ->
                        KeyVnOptionChip(
                            label = translateLanguageLabel(lang),
                            selected = pair.source == lang,
                            onClick = { onUpdatePair(TranslateHelper.selectSource(pair, lang)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8)) {
                Text(
                    text = stringResource(R.string.translate_settings_target_label),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
                ) {
                    languages.forEach { lang ->
                        KeyVnOptionChip(
                            label = translateLanguageLabel(lang),
                            selected = pair.target == lang,
                            onClick = { onUpdatePair(TranslateHelper.selectTarget(pair, lang)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            KeyVnSecondaryButton(
                text = "${translateLanguageLabel(pair.source)} ⇄ ${translateLanguageLabel(pair.target)} · ${stringResource(R.string.translate_settings_swap_button)}",
                onClick = { onUpdatePair(TranslateHelper.swap(pair)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun translateLanguageLabel(lang: TranslateHelper.TranslateLanguage): String = when (lang) {
    TranslateHelper.TranslateLanguage.VI -> stringResource(R.string.translate_settings_lang_vi)
    TranslateHelper.TranslateLanguage.EN -> stringResource(R.string.translate_settings_lang_en)
    TranslateHelper.TranslateLanguage.ZH_CN -> stringResource(R.string.translate_settings_lang_zh)
}

private fun setToolbarKeyEnabled(prefs: SharedPreferences, key: ToolbarKey, enabled: Boolean) {
    val raw = prefs.getString(Settings.PREF_TOOLBAR_KEYS, defaultToolbarPref) ?: defaultToolbarPref
    val entries = raw.split(Separators.ENTRY).filter { it.isNotBlank() }.toMutableList()
    val prefix = key.name + Separators.KV
    val existingIndex = entries.indexOfFirst { it.startsWith(prefix) }
    val updatedEntry = prefix + enabled.toString()
    if (existingIndex >= 0) {
        entries[existingIndex] = updatedEntry
    } else {
        entries.add(0, updatedEntry)
    }
    prefs.edit { putString(Settings.PREF_TOOLBAR_KEYS, entries.joinToString(Separators.ENTRY)) }
}

@Composable
fun SoundAndHapticsScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0) Log.v("KeyVN", "recompose")

    val soundOn = prefs.getBoolean(Settings.PREF_SOUND_ON, Defaults.PREF_SOUND_ON)
    val vibrateOn = prefs.getBoolean(Settings.PREF_VIBRATE_ON, Defaults.PREF_VIBRATE_ON)
    val hasVibrator = AudioAndHapticFeedbackManager.getInstance().hasVibrator()

    val items = listOfNotNull(
        R.string.settings_category_sound,
        Settings.PREF_SOUND_ON,
        Settings.PREF_KEYPRESS_SOUND_PROFILE,
        if (soundOn) Settings.PREF_KEYPRESS_SOUND_VOLUME else null,
        R.string.settings_category_haptics,
        if (hasVibrator) Settings.PREF_VIBRATE_ON else null,
        if (hasVibrator && vibrateOn) Settings.PREF_VIBRATION_DURATION_SETTINGS else null,
        if (hasVibrator && vibrateOn) Settings.PREF_VIBRATE_IN_DND_MODE else null,
        Settings.PREF_POPUP_ON,
    )

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_sound_haptics),
        settings = emptyList(),
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
            ) {
                RenderPreferenceKeyList(items)
                Spacer(Modifier.height(KeyVnDesign.Space16))
            }
        }
    }
}

@Composable
fun ClipboardAndDictionaryScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0) Log.v("KeyVN", "recompose")

    val clipboardEnabled = prefs.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, Defaults.PREF_ENABLE_CLIPBOARD_HISTORY)
    val items = listOfNotNull(
        R.string.settings_category_clipboard_history,
        Settings.PREF_ENABLE_CLIPBOARD_HISTORY,
        if (clipboardEnabled) Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME else null,
        if (clipboardEnabled) Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST else null,
        if (clipboardEnabled) Settings.PREF_CLIPBOARD_USE_FILES else null,
        if (clipboardEnabled && prefs.getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES))
            Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT else null,
    )

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_clipboard_dictionary),
        settings = emptyList(),
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
            ) {
                RenderPreferenceKeyList(items)
                Spacer(Modifier.height(KeyVnDesign.Space16))
            }
        }
    }
}

@Composable
private fun RenderPreferenceKeyList(items: List<Any>) {
    items.forEach { item ->
        if (item is Int) {
            helium314.keyboard.settings.preferences.PreferenceCategory(stringResource(item))
        } else {
            SettingsActivity.settingsContainer[item]?.Preference()
        }
    }
}
