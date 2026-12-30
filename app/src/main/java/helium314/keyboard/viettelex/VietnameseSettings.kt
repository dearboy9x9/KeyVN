// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference
import java.util.Locale

fun createVietnameseSettings(context: Context) = listOf(
    Setting(context, VietTelexSettings.PREF_FREE_MARKING,
        R.string.vn_free_marking_title, R.string.vn_free_marking_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
    Setting(context, VietTelexSettings.PREF_SIMPLE_TELEX,
        R.string.vn_simple_telex_title, R.string.vn_simple_telex_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
    Setting(context, VietTelexSettings.PREF_CONTEXTUAL_ENGLISH,
        R.string.vn_contextual_english_title, R.string.vn_contextual_english_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
    Setting(context, VietTelexSettings.PREF_AUTO_FIX_ADJACENT,
        R.string.vn_auto_fix_adjacent_title, R.string.vn_auto_fix_adjacent_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
    Setting(context, VietTelexSettings.PREF_VIET_TELEX_SLIP_FIX,
        R.string.vn_telex_slip_fix_title, R.string.vn_telex_slip_fix_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
    Setting(context, VietTelexSettings.PREF_VIET_SLIP_IGNORED_WORDS,
        R.string.vn_slip_ignored_words_title
    ) { setting ->
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        var showDialog by rememberSaveable { mutableStateOf(false) }
        var words by remember { mutableStateOf(VietTelexSettings.getIgnoredWordsSorted(prefs)) }
        val desc = if (words.isEmpty()) {
            stringResource(R.string.vn_slip_ignored_words_empty)
        } else {
            stringResource(R.string.vn_slip_ignored_words_count, words.size)
        }
        Preference(
            name = setting.title,
            description = desc,
            onClick = {
                words = VietTelexSettings.getIgnoredWordsSorted(prefs)
                showDialog = true
            }
        )
        if (showDialog) {
            VietSlipIgnoredWordsDialog(
                title = setting.title,
                words = words,
                onRemoveWord = { word ->
                    VietTelexSettings.removeIgnoredWord(prefs, word)
                    words = VietTelexSettings.getIgnoredWordsSorted(prefs)
                },
                onClearAll = {
                    VietTelexSettings.clearIgnoredWords(prefs)
                    words = emptyList()
                },
                onDismiss = { showDialog = false },
            )
        }
    },
    Setting(context, VietTelexSettings.PREF_AUTO_RESTORE,
        R.string.vn_auto_restore_title, R.string.vn_auto_restore_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
    Setting(context, VietTelexSettings.PREF_LIVE_SPELL_CHECK,
        R.string.vn_live_spell_check_title, R.string.vn_live_spell_check_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
    Setting(context, VietTelexSettings.PREF_RE_EDIT_WORDS,
        R.string.vn_re_edit_words_title, R.string.vn_re_edit_words_summary
    ) {
        SwitchPreference(it, VietTelexSettings.DEFAULT)
    },
)

/** Vietnamese Telex options shown on the language (subtype) screen; nothing for other languages. */
@Composable
fun VietnameseSubtypeSettings(locale: Locale) {
    if (locale.language != "vi") return
    HorizontalDivider()
    Text(
        stringResource(R.string.settings_category_vietnamese_telex),
        style = MaterialTheme.typography.titleMedium
    )
    VietTelexSettings.ALL_KEYS.forEach { key ->
        SettingsActivity.settingsContainer[key]?.Preference()
    }
}

@Composable
fun VietSlipIgnoredWordsDialog(
    title: String,
    words: List<String>,
    onRemoveWord: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    ThreeButtonAlertDialog(
        onDismissRequest = onDismiss,
        onConfirmed = onDismiss,
        confirmButtonText = null,
        cancelButtonText = stringResource(android.R.string.ok),
        neutralButtonText = if (words.isNotEmpty()) {
            stringResource(R.string.vn_slip_ignored_words_clear_all)
        } else null,
        onNeutral = {
            onClearAll()
            onDismiss()
        },
        scrollContent = true,
        title = { Text(title) },
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (words.isEmpty()) {
                    Text(
                        text = stringResource(R.string.vn_slip_ignored_words_empty),
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        text = stringResource(R.string.vn_slip_ignored_words_dialog_hint),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    words.forEach { word ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRemoveWord(word) }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = word, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "✕",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    )
}
