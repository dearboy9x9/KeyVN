// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.AiProofreadHelper
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.dialogs.TextInputDialog
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference

@Composable
fun AiProofreadScreen(
    onClickBack: () -> Unit,
) {
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "trigger recomposition on preference change")

    val items = listOf(
        R.string.settings_category_ai_proofread,
        Settings.PREF_AI_API_KEY,
        SettingsWithoutKey.AI_PROOFREAD_TEST_CONNECTION,
        Settings.PREF_AI_MODEL,
        Settings.PREF_DOUBLE_SPACE_AI_PROOFREAD,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_ai_proofread),
        settings = items
    )
}

fun createAiProofreadSettings(context: Context) = listOf(
    Setting(context, Settings.PREF_AI_API_KEY, R.string.ai_api_key_title, R.string.ai_api_key_guide) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        val prefs = LocalContext.current.prefs()
        val currentKey = AiProofreadHelper.getApiKey(prefs)
        val displayDesc = if (currentKey.isEmpty()) {
            stringResource(R.string.ai_api_key_not_set)
        } else {
            AiProofreadHelper.maskApiKey(currentKey)
        }
        Preference(
            name = setting.title,
            description = displayDesc,
            onClick = { showDialog = true }
        )
        if (showDialog) {
            TextInputDialog(
                onDismissRequest = { showDialog = false },
                onConfirmed = { input ->
                    prefs.edit { putString(setting.key, input.trim()) }
                },
                initialText = currentKey,
                title = { Text(setting.title) },
                description = { Text(stringResource(R.string.ai_api_key_guide)) },
                checkTextValid = { true },
                onNeutral = {
                    prefs.edit { remove(setting.key) }
                    showDialog = false
                },
                neutralButtonText = stringResource(R.string.ai_api_key_clear)
            )
        }
    },
    Setting(context, SettingsWithoutKey.AI_PROOFREAD_TEST_CONNECTION, R.string.ai_test_connection_title, R.string.ai_test_connection_summary) { setting ->
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        var isTesting by remember { mutableStateOf(false) }
        var statusMessage by remember { mutableStateOf<String?>(null) }
        var dialogMessage by remember { mutableStateOf<String?>(null) }

        Preference(
            name = setting.title,
            description = when {
                isTesting -> stringResource(R.string.ai_test_connection_testing)
                statusMessage != null -> statusMessage
                else -> setting.description
            },
            onClick = {
                if (isTesting) return@Preference
                val apiKey = AiProofreadHelper.getApiKey(prefs)
                if (apiKey.isEmpty()) {
                    val msg = ctx.getString(R.string.ai_proofread_no_api_key)
                    statusMessage = msg
                    dialogMessage = msg
                    return@Preference
                }
                val model = AiProofreadHelper.getModel(prefs)
                isTesting = true
                statusMessage = null
                AiProofreadHelper.testConnectionAsync(apiKey, model) { result ->
                    isTesting = false
                    val msg = when (result) {
                        is AiProofreadHelper.AiResult.Success ->
                            ctx.getString(R.string.ai_test_connection_success, result.correctedText)
                        is AiProofreadHelper.AiResult.Error ->
                            AiProofreadHelper.formatErrorMessage(ctx, result)
                    }
                    statusMessage = msg
                    dialogMessage = msg
                }
            }
        )
        dialogMessage?.let { msg ->
            InfoDialog(msg) { dialogMessage = null }
        }
    },
    Setting(context, Settings.PREF_AI_MODEL, R.string.ai_model_title) { setting ->
        ListPreference(
            setting = setting,
            items = listOf(
                stringResource(R.string.ai_model_flash_lite) to AiProofreadHelper.MODEL_FLASH_LITE,
                stringResource(R.string.ai_model_hydrogen) to AiProofreadHelper.MODEL_HYDROGEN,
                stringResource(R.string.ai_model_flash) to AiProofreadHelper.MODEL_FLASH,
            ),
            default = Defaults.PREF_AI_MODEL
        )
    },
    Setting(context, Settings.PREF_DOUBLE_SPACE_AI_PROOFREAD, R.string.ai_double_space_title, R.string.ai_double_space_summary) {
        SwitchPreference(it, Defaults.PREF_DOUBLE_SPACE_AI_PROOFREAD)
    },
)

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AiProofreadScreen { }
        }
    }
}
