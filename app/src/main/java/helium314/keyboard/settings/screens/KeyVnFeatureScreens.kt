// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.ui.KeyVnCard
import helium314.keyboard.settings.ui.KeyVnCardDivider
import helium314.keyboard.settings.ui.KeyVnDesign
import helium314.keyboard.settings.ui.KeyVnSettingsRow
import helium314.keyboard.viettelex.VietTelexSettings

@Composable
fun VietnameseTypingScreen(
    onClickBack: () -> Unit,
    onClickLanguages: () -> Unit,
    onClickTextCorrection: () -> Unit,
) {
    val ctx = LocalContext.current
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0) Log.v("KeyVN", "recompose")
    val enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
    val languagesSummary = enabledSubtypes.joinToString(", ") { it.displayName() }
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
                        KeyVnCardDivider()
                        KeyVnSettingsRow(
                            title = stringResource(R.string.settings_link_text_correction_title),
                            subtitle = stringResource(R.string.settings_screen_correction),
                            iconRes = R.drawable.ic_settings_correction,
                            onClick = onClickTextCorrection,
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
fun SoundAndHapticsScreen(
    onClickBack: () -> Unit,
    onClickMorePreferences: () -> Unit,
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
                Column(modifier = Modifier.padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space12)) {
                    KeyVnCard {
                        KeyVnSettingsRow(
                            title = stringResource(R.string.settings_link_more_preferences_title),
                            subtitle = stringResource(R.string.settings_screen_preferences),
                            iconRes = R.drawable.ic_settings_preferences,
                            onClick = onClickMorePreferences,
                            trailing = { NextScreenIcon() },
                        )
                    }
                }
                Spacer(Modifier.height(KeyVnDesign.Space16))
            }
        }
    }
}

@Composable
fun ClipboardAndDictionaryScreen(
    onClickBack: () -> Unit,
    onClickPersonalDictionaries: () -> Unit,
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
        R.string.settings_category_personal_words,
        VietTelexSettings.PREF_VIET_SLIP_IGNORED_WORDS,
        Settings.PREF_KEY_USE_PERSONALIZED_DICTS,
        Settings.PREF_BIGRAM_PREDICTIONS,
        SettingsWithoutKey.EDIT_PERSONAL_DICTIONARY,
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
                Column(modifier = Modifier.padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space12)) {
                    KeyVnCard {
                        KeyVnSettingsRow(
                            title = stringResource(R.string.settings_item_shortcuts_learned_title),
                            subtitle = stringResource(R.string.settings_item_shortcuts_learned_summary),
                            iconRes = R.drawable.ic_dictionary,
                            onClick = onClickPersonalDictionaries,
                            trailing = { NextScreenIcon() },
                        )
                    }
                }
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
