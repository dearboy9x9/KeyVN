// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.edit
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.AiProofreadHelper
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.IntentUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.UpdateChecker
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsLocaleHelper
import helium314.keyboard.settings.filePicker
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.BackupRestoreDialogHost
import helium314.keyboard.settings.ui.KeyVnCard
import helium314.keyboard.settings.ui.KeyVnCardDivider
import helium314.keyboard.settings.ui.KeyVnDesign
import helium314.keyboard.settings.ui.KeyVnSectionHeader
import helium314.keyboard.settings.ui.KeyVnSettingsRow
import helium314.keyboard.settings.ui.KeyVnSlidingPillTabs
import helium314.keyboard.settings.ui.KeyVnSwitchRow
import helium314.keyboard.viettelex.PersonalShortcutExpander
import kotlin.math.roundToInt

@Composable
fun MainSettingsScreen(
    onClickAbout: () -> Unit,
    onClickAiProofread: () -> Unit,
    onClickVietnameseTyping: () -> Unit,
    onClickSoundAndHaptics: () -> Unit,
    onClickTranslate: () -> Unit,
    onClickClipboardAndDictionary: () -> Unit,
    onClickPersonalDictionaries: () -> Unit,
    onClickLivePreview: () -> Unit,
    onClickAdvanced: () -> Unit,
    onClickAppearance: () -> Unit,
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val settingsActivity = ctx.getActivity() as? SettingsActivity
    val prefTick = settingsActivity?.prefChanged?.collectAsState()
    if ((prefTick?.value ?: 0) < 0) Log.v("KeyVN", "recompose")
    val uiLanguage = settingsActivity?.uiLanguageFlow?.collectAsState()?.value
        ?: SettingsLocaleHelper.getLanguage(ctx.prefs())

    var showBackupDialog by rememberSaveable { mutableStateOf(false) }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.ime_settings),
        settings = emptyList(),
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(horizontal = KeyVnDesign.Space16),
            ) {
                Spacer(Modifier.height(KeyVnDesign.Space12))

                SettingsLanguageSwitcherCard(
                    uiLanguage = uiLanguage,
                    onSelectLanguage = { lang ->
                        if (settingsActivity != null) {
                            settingsActivity.setUiLanguage(lang)
                        } else {
                            SettingsLocaleHelper.setLanguage(ctx.prefs(), lang)
                        }
                    },
                )

                VietnameseAiGroupCard(
                    uiLanguage = uiLanguage,
                    onClickVietnameseTyping = onClickVietnameseTyping,
                    onClickAiProofread = onClickAiProofread,
                    onClickTranslate = onClickTranslate,
                )

                AppearanceSoundGroupCard(
                    onClickAppearance = onClickAppearance,
                    onClickLivePreview = onClickLivePreview,
                    onClickSoundAndHaptics = onClickSoundAndHaptics,
                )

                ClipboardDictionaryGroupCard(
                    onClickClipboard = onClickClipboardAndDictionary,
                    onClickPersonalDictionaries = onClickPersonalDictionaries,
                )

                BackupRestoreGroupCard(
                    onClickBackupRestore = { showBackupDialog = true },
                )

                InfoUpdatesGroupCard(
                    onClickAbout = onClickAbout,
                )

                AdvancedDrawerGroupCard(
                    onClickAdvanced = onClickAdvanced,
                )

                Spacer(Modifier.height(KeyVnDesign.Space24))
            }
        }
    }

    BackupRestoreDialogHost(
        showDialog = showBackupDialog,
        onDismiss = { showBackupDialog = false },
    )
}

@Composable
private fun SettingsLanguageSwitcherCard(
    uiLanguage: String,
    onSelectLanguage: (String) -> Unit,
) {
    val selectedIndex = if (uiLanguage == SettingsLocaleHelper.LANG_EN) 1 else 0
    KeyVnCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KeyVnDesign.Space8),
            verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
        ) {
            Text(
                text = stringResource(R.string.settings_ui_language_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = KeyVnDesign.Space4),
            )
            KeyVnSlidingPillTabs(
                options = listOf(
                    stringResource(R.string.settings_ui_language_vi),
                    stringResource(R.string.settings_ui_language_en),
                ),
                selectedIndex = selectedIndex,
                onSelected = { index ->
                    onSelectLanguage(if (index == 1) SettingsLocaleHelper.LANG_EN else SettingsLocaleHelper.LANG_VI)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun VietnameseAiGroupCard(
    uiLanguage: String,
    onClickVietnameseTyping: () -> Unit,
    onClickAiProofread: () -> Unit,
    onClickTranslate: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val displayLocale = SettingsLocaleHelper.toLocale(uiLanguage)
    val enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
    val telexSubtitle = enabledSubtypes.joinToString(", ") { it.displayName(displayLocale) }
        .ifBlank { stringResource(R.string.settings_item_telex_summary_fallback) }
    val hasApiKey = AiProofreadHelper.getApiKey(prefs).isNotEmpty()
    val aiSubtitle = if (hasApiKey) {
        stringResource(R.string.settings_item_ai_gemini_configured)
    } else {
        stringResource(R.string.settings_item_ai_gemini_offline)
    }
    var mathEnabled by remember {
        mutableStateOf(prefs.getBoolean(Settings.PREF_MATH_EVAL_ENABLED, Defaults.PREF_MATH_EVAL_ENABLED))
    }

    KeyVnSectionHeader(stringResource(R.string.settings_group_vietnamese_ai))
    KeyVnCard {
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_telex_title),
            subtitle = telexSubtitle,
            iconRes = R.drawable.ic_settings_languages,
            onClick = onClickVietnameseTyping,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_ai_gemini_title),
            subtitle = aiSubtitle,
            iconRes = R.drawable.ic_ai_proofread,
            onClick = onClickAiProofread,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_translate_title),
            subtitle = stringResource(R.string.settings_item_translate_summary),
            iconRes = R.drawable.ic_translate,
            onClick = onClickTranslate,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSwitchRow(
            title = stringResource(R.string.math_eval_title),
            subtitle = stringResource(R.string.math_eval_summary),
            iconRes = R.drawable.ic_autocorrect,
            checked = mathEnabled,
            onCheckedChange = { checked ->
                mathEnabled = checked
                prefs.edit { putBoolean(Settings.PREF_MATH_EVAL_ENABLED, checked) }
            },
        )
    }
}

@Composable
private fun AppearanceSoundGroupCard(
    onClickAppearance: () -> Unit,
    onClickLivePreview: () -> Unit,
    onClickSoundAndHaptics: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()

    val dayNight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    val dayTheme = prefs.getString(Settings.PREF_THEME_COLORS, Defaults.PREF_THEME_COLORS)!!
        .getStringResourceOrName("theme_name_", ctx)
    val nightTheme = prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, Defaults.PREF_THEME_COLORS_NIGHT)!!
        .getStringResourceOrName("theme_name_", ctx)
    val themeSubtitle = if (dayNight) {
        stringResource(R.string.settings_item_theme_summary_auto, dayTheme, nightTheme)
    } else {
        stringResource(R.string.settings_item_theme_summary_fixed, dayTheme)
    }

    val previewSnapshot = KeyboardPreviewDraft.fromPreferences(prefs)
    val heightPct = (Settings.readHeightScale(prefs, false, false) * 100f).roundToInt()
    val livePreviewSubtitle = stringResource(
        R.string.settings_item_live_preview_summary,
        heightPct,
        previewSnapshot.estimatedBottomPaddingDp,
    )

    val soundOn = prefs.getBoolean(Settings.PREF_SOUND_ON, Defaults.PREF_SOUND_ON)
    val soundProfile = AudioAndHapticFeedbackManager.normalizeSoundProfile(
        prefs.getString(Settings.PREF_KEYPRESS_SOUND_PROFILE, Defaults.PREF_KEYPRESS_SOUND_PROFILE)
    )
    val soundLabel = if (!soundOn) {
        stringResource(R.string.settings_state_off)
    } else if (soundProfile == AudioAndHapticFeedbackManager.SOUND_PROFILE_UNIFIED_STANDARD) {
        stringResource(R.string.keypress_sound_profile_unified_standard)
    } else {
        stringResource(R.string.keypress_sound_profile_leobog_hi8se)
    }
    val vibrateLabel = if (prefs.getBoolean(Settings.PREF_VIBRATE_ON, Defaults.PREF_VIBRATE_ON)) {
        stringResource(R.string.settings_state_on)
    } else {
        stringResource(R.string.settings_state_off)
    }
    val soundSubtitle = stringResource(R.string.settings_item_sound_haptics_summary, soundLabel, vibrateLabel)

    KeyVnSectionHeader(stringResource(R.string.settings_group_appearance_sound))
    KeyVnCard {
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_theme_title),
            subtitle = themeSubtitle,
            iconRes = R.drawable.ic_settings_appearance,
            onClick = onClickAppearance,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_live_preview_title),
            subtitle = livePreviewSubtitle,
            iconRes = R.drawable.ic_settings_layout,
            onClick = onClickLivePreview,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_sound_haptics_title),
            subtitle = soundSubtitle,
            iconRes = R.drawable.ic_settings_preferences,
            onClick = onClickSoundAndHaptics,
            trailing = { NextScreenIcon() },
        )
    }
}

@Composable
private fun ClipboardDictionaryGroupCard(
    onClickClipboard: () -> Unit,
    onClickPersonalDictionaries: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()

    val clipEnabled = prefs.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, Defaults.PREF_ENABLE_CLIPBOARD_HISTORY)
    val retentionMinutes = prefs.getInt(
        Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME,
        Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME
    )
    val clipSubtitle = when {
        !clipEnabled -> stringResource(R.string.settings_item_clipboard_summary_off)
        retentionMinutes > 120 -> stringResource(R.string.settings_item_clipboard_summary_unlimited)
        else -> stringResource(R.string.settings_item_clipboard_summary_minutes, retentionMinutes)
    }
    val storedAutoExpand = prefs.getBoolean(
        Settings.PREF_AUTO_EXPAND_PERSONAL_SHORTCUTS,
        Defaults.PREF_AUTO_EXPAND_PERSONAL_SHORTCUTS,
    )
    var autoExpandShortcuts by remember(storedAutoExpand) {
        mutableStateOf(storedAutoExpand)
    }
    val exportShortcutsLauncher = filePicker { uri ->
        val mainHandler = Handler(Looper.getMainLooper())
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                val entries = PersonalShortcutExpander.loadAllShortcutsForExport(ctx)
                val prepared = PersonalShortcutExpander.prepareShortcutsForExport(entries)
                val jsonPayload = PersonalShortcutExpander.serializeShortcutsToJson(entries)
                val outputStream = ctx.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Cannot open output stream")
                outputStream.use { os ->
                    os.write(jsonPayload.toByteArray(Charsets.UTF_8))
                    os.flush()
                }
                val toastMsg = if (prepared.isEmpty()) {
                    ctx.getString(R.string.export_shortcuts_empty_toast)
                } else {
                    ctx.getString(R.string.export_shortcuts_success_toast, prepared.size)
                }
                mainHandler.post {
                    Toast.makeText(ctx.applicationContext, toastMsg, Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                Log.w("MainSettingsScreen", "Failed to export personal shortcuts", t)
                val errMsg = ctx.getString(R.string.export_shortcuts_error_toast, t.message ?: "I/O")
                mainHandler.post {
                    Toast.makeText(ctx.applicationContext, errMsg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    KeyVnSectionHeader(stringResource(R.string.settings_group_clipboard_dictionary))
    KeyVnCard {
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_clipboard_title),
            subtitle = clipSubtitle,
            iconRes = R.drawable.ic_clipboard_select_mode,
            onClick = onClickClipboard,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_shortcuts_learned_title),
            subtitle = stringResource(R.string.settings_item_shortcuts_learned_summary),
            iconRes = R.drawable.ic_dictionary,
            onClick = onClickPersonalDictionaries,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_export_shortcuts_title),
            subtitle = stringResource(R.string.settings_item_export_shortcuts_summary),
            iconRes = R.drawable.ic_share,
            onClick = {
                val intent = IntentUtils.getResolvableTypeIntent(ctx, "application/json")
                    .setAction(Intent.ACTION_CREATE_DOCUMENT)
                    .putExtra(Intent.EXTRA_TITLE, PersonalShortcutExpander.defaultExportFileName())
                exportShortcutsLauncher.launch(intent)
            },
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSwitchRow(
            title = stringResource(R.string.settings_item_auto_expand_shortcuts_title),
            subtitle = stringResource(R.string.settings_item_auto_expand_shortcuts_summary),
            iconRes = R.drawable.ic_autocorrect,
            checked = autoExpandShortcuts,
            onCheckedChange = { checked ->
                autoExpandShortcuts = checked
                prefs.edit { putBoolean(Settings.PREF_AUTO_EXPAND_PERSONAL_SHORTCUTS, checked) }
            },
        )
    }
}

@Composable
private fun BackupRestoreGroupCard(
    onClickBackupRestore: () -> Unit,
) {
    KeyVnSectionHeader(stringResource(R.string.settings_group_backup_restore))
    KeyVnCard {
        KeyVnSettingsRow(
            title = stringResource(R.string.backup_restore_title),
            subtitle = stringResource(R.string.settings_item_backup_summary),
            iconRes = R.drawable.ic_share,
            onClick = onClickBackupRestore,
            trailing = { NextScreenIcon() },
        )
    }
}

@Composable
private fun InfoUpdatesGroupCard(
    onClickAbout: () -> Unit,
) {
    val cleanVersion = remember { UpdateChecker.normalizeDisplayVersion(BuildConfig.VERSION_NAME) }
    val brandSubtitle = "${stringResource(R.string.keyvn_slogan)} · v$cleanVersion"

    KeyVnSectionHeader(stringResource(R.string.settings_group_info_updates))
    KeyVnCard {
        CheckForUpdatesCardRow()
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_about_title),
            subtitle = brandSubtitle,
            iconRes = R.drawable.ic_settings_about,
            onClick = onClickAbout,
            trailing = { NextScreenIcon() },
        )
    }
}

@Composable
private fun AdvancedDrawerGroupCard(
    onClickAdvanced: () -> Unit,
) {
    KeyVnSectionHeader(stringResource(R.string.settings_group_advanced))
    KeyVnCard {
        KeyVnSettingsRow(
            title = stringResource(R.string.settings_item_advanced_title),
            subtitle = stringResource(R.string.settings_item_advanced_summary),
            iconRes = R.drawable.ic_settings_advanced,
            onClick = onClickAdvanced,
            trailing = { NextScreenIcon() },
        )
    }
}

@Preview
@Composable
private fun PreviewScreen() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            MainSettingsScreen({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }
}
