// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.IntentUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.UpdateChecker
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsContainer
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.ui.KeyVnCard
import helium314.keyboard.settings.ui.KeyVnCardDivider
import helium314.keyboard.settings.ui.KeyVnDesign
import helium314.keyboard.settings.ui.KeyVnSectionHeader
import helium314.keyboard.settings.ui.KeyVnSettingsRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun AboutScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    var versionTapCount by rememberSaveable { mutableIntStateOf(0) }
    var logUnlocked by rememberSaveable {
        mutableStateOf(
            BuildConfig.DEBUG || prefs.getBoolean(DebugSettings.PREF_SHOW_DEBUG_SETTINGS, Defaults.PREF_SHOW_DEBUG_SETTINGS)
        )
    }
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var showLicenseDialog by rememberSaveable { mutableStateOf(false) }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_about),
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
                    .padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space16),
                verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space16),
            ) {
                AboutBrandCard(
                    logUnlocked = logUnlocked,
                    onTapVersion = {
                        if (logUnlocked) return@AboutBrandCard
                        versionTapCount++
                        val remaining = 7 - versionTapCount
                        when {
                            remaining <= 0 -> {
                                logUnlocked = true
                                prefs.edit { putBoolean(DebugSettings.PREF_SHOW_DEBUG_SETTINGS, true) }
                                Toast.makeText(ctx, R.string.about_developer_unlocked, Toast.LENGTH_LONG).show()
                            }
                            remaining in 1..2 -> {
                                Toast.makeText(
                                    ctx,
                                    ctx.getString(R.string.about_developer_unlock_countdown, remaining),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                )

                AboutLinksCard(
                    onClickPrivacy = { showPrivacyDialog = true },
                    onClickLicense = { showLicenseDialog = true },
                )

                if (logUnlocked) {
                    AboutDiagnosticsCard()
                }
            }
        }
    }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyDialog = false })
    }
    if (showLicenseDialog) {
        LicenseAndCreditsDialog(onDismiss = { showLicenseDialog = false })
    }
}

@Composable
private fun AboutBrandCard(
    logUnlocked: Boolean,
    onTapVersion: () -> Unit,
) {
    val cleanVersion = remember { UpdateChecker.normalizeDisplayVersion(BuildConfig.VERSION_NAME) }
    val versionText = stringResource(R.string.about_version_badge, cleanVersion)
    KeyVnCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KeyVnDesign.Space12),
            horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KeyVnAppLauncherIcon(sizeDp = 56)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space4),
            ) {
                Text(
                    text = stringResource(R.string.english_ime_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.keyvn_slogan),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(KeyVnDesign.Space4))
                Box(
                    modifier = Modifier
                        .heightIn(min = KeyVnDesign.MinTouchTarget)
                        .clip(KeyVnDesign.InnerControlShape)
                        .semantics {
                            contentDescription = versionText
                            role = Role.Button
                        }
                        .clickable(onClick = onTapVersion),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(KeyVnDesign.Space8))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
                            .padding(horizontal = KeyVnDesign.Space12, vertical = KeyVnDesign.Space4),
                    ) {
                        Text(
                            text = versionText,
                            style = MaterialTheme.typography.labelMedium.merge(KeyVnDesign.TabularNumStyle),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                if (!logUnlocked) {
                    Text(
                        text = stringResource(R.string.about_developer_unlock_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutLinksCard(
    onClickPrivacy: () -> Unit,
    onClickLicense: () -> Unit,
) {
    val ctx = LocalContext.current
    KeyVnCard {
        KeyVnSettingsRow(
            title = stringResource(R.string.about_github_link),
            subtitle = stringResource(R.string.about_github_subtitle),
            iconRes = R.drawable.ic_settings_about_github,
            onClick = { openExternalUrl(ctx, Links.GITHUB) },
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.privacy_policy_title),
            subtitle = stringResource(R.string.privacy_policy_summary),
            iconRes = R.drawable.ic_settings_about,
            onClick = onClickPrivacy,
            trailing = { NextScreenIcon() },
        )
        KeyVnCardDivider()
        KeyVnSettingsRow(
            title = stringResource(R.string.license_credits_title),
            subtitle = stringResource(R.string.license_credits_summary),
            iconRes = R.drawable.ic_settings_about_license,
            onClick = onClickLicense,
            trailing = { NextScreenIcon() },
        )
    }
}

@Composable
private fun AboutDiagnosticsCard() {
    Column {
        KeyVnSectionHeader(stringResource(R.string.about_diagnostic_section))
        KeyVnCard {
            SaveLogCardRow()
        }
    }
}

@Composable
fun KeyVnAppLauncherIcon(sizeDp: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val px = sizeDp.dpToPx(LocalResources.current)
    val bitmap = remember(ctx, px) {
        ContextCompat.getDrawable(ctx, R.mipmap.ic_launcher_round)?.toBitmap(px, px)?.asImageBitmap()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = stringResource(R.string.english_ime_name),
            modifier = modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(KeyVnDesign.Space12)),
        )
    }
}

@Composable
fun CheckForUpdatesCardRow() {
    val ctx = LocalContext.current
    var isChecking by remember { mutableStateOf(false) }
    var dialogResult by remember { mutableStateOf<UpdateChecker.UpdateResult?>(null) }

    val cleanCurrent = remember { UpdateChecker.normalizeDisplayVersion(BuildConfig.VERSION_NAME) }
    val subtitle = if (isChecking) {
        stringResource(R.string.check_for_updates_checking)
    } else {
        stringResource(R.string.check_for_updates_current_version, cleanCurrent)
    }

    KeyVnSettingsRow(
        title = stringResource(R.string.check_for_updates_title),
        subtitle = subtitle,
        iconRes = R.drawable.ic_settings_update,
        onClick = {
            if (isChecking) return@KeyVnSettingsRow
            if (UpdateChecker.isInstalledFromPlayStore(ctx)) {
                UpdateChecker.openPlayStoreListing(ctx)
                return@KeyVnSettingsRow
            }
            isChecking = true
            UpdateChecker.checkForUpdatesAsync(BuildConfig.VERSION_NAME) { result ->
                isChecking = false
                dialogResult = result
            }
        },
        trailing = {
            if (isChecking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                NextScreenIcon()
            }
        }
    )

    UpdateResultDialogHost(
        result = dialogResult,
        onDismiss = { dialogResult = null },
    )
}

@Composable
fun CheckForUpdatesPreference() {
    val ctx = LocalContext.current
    var isChecking by remember { mutableStateOf(false) }
    var dialogResult by remember { mutableStateOf<UpdateChecker.UpdateResult?>(null) }

    val cleanCurrent = remember { UpdateChecker.normalizeDisplayVersion(BuildConfig.VERSION_NAME) }
    val subtitle = if (isChecking) {
        stringResource(R.string.check_for_updates_checking)
    } else {
        stringResource(R.string.check_for_updates_current_version, cleanCurrent)
    }

    Preference(
        name = stringResource(R.string.check_for_updates_title),
        description = subtitle,
        icon = R.drawable.ic_settings_update,
        onClick = {
            if (isChecking) return@Preference
            if (UpdateChecker.isInstalledFromPlayStore(ctx)) {
                UpdateChecker.openPlayStoreListing(ctx)
                return@Preference
            }
            isChecking = true
            UpdateChecker.checkForUpdatesAsync(BuildConfig.VERSION_NAME) { result ->
                isChecking = false
                dialogResult = result
            }
        }
    ) {
        if (isChecking) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp
            )
        }
    }

    UpdateResultDialogHost(
        result = dialogResult,
        onDismiss = { dialogResult = null },
    )
}

@Composable
private fun UpdateResultDialogHost(
    result: UpdateChecker.UpdateResult?,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    when (result) {
        is UpdateChecker.UpdateResult.UpdateAvailable -> {
            val changelogText = result.changelog.ifBlank {
                stringResource(R.string.update_available_no_notes)
            }
            ThreeButtonAlertDialog(
                onDismissRequest = onDismiss,
                onConfirmed = {
                    UpdateChecker.openUrlInBrowser(ctx, result.apkDownloadUrl)
                },
                confirmButtonText = stringResource(R.string.update_download_apk),
                cancelButtonText = stringResource(R.string.update_later),
                neutralButtonText = stringResource(R.string.update_view_github),
                onNeutral = {
                    onDismiss()
                    UpdateChecker.openUrlInBrowser(ctx, result.htmlUrl)
                },
                scrollContent = true,
                title = { Text(stringResource(R.string.update_available_title, result.latestVersion)) },
                content = { Text(changelogText) }
            )
        }
        is UpdateChecker.UpdateResult.UpToDate -> {
            ThreeButtonAlertDialog(
                onDismissRequest = onDismiss,
                onConfirmed = onDismiss,
                confirmButtonText = null,
                cancelButtonText = stringResource(R.string.dialog_close),
                neutralButtonText = stringResource(R.string.update_view_github),
                onNeutral = {
                    onDismiss()
                    UpdateChecker.openUrlInBrowser(ctx, result.htmlUrl)
                },
                title = { Text(stringResource(R.string.check_for_updates_title)) },
                content = {
                    Text(stringResource(R.string.update_up_to_date_message, result.currentVersion))
                }
            )
        }
        is UpdateChecker.UpdateResult.Error -> {
            ThreeButtonAlertDialog(
                onDismissRequest = onDismiss,
                onConfirmed = {
                    UpdateChecker.openUrlInBrowser(ctx, UpdateChecker.FALLBACK_RELEASES_URL)
                },
                confirmButtonText = stringResource(R.string.update_open_manual_download),
                cancelButtonText = stringResource(R.string.dialog_close),
                title = { Text(stringResource(R.string.check_for_updates_title)) },
                content = { Text(UpdateChecker.formatErrorMessage(ctx, result)) }
            )
        }
        null -> Unit
    }
}

@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    ThreeButtonAlertDialog(
        onDismissRequest = onDismiss,
        onConfirmed = onDismiss,
        confirmButtonText = null,
        cancelButtonText = stringResource(R.string.dialog_close),
        scrollContent = true,
        title = { Text(stringResource(R.string.privacy_policy_title)) },
        content = {
            Text(
                text = stringResource(R.string.privacy_policy_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
    )
}

@Composable
fun LicenseAndCreditsDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    ThreeButtonAlertDialog(
        onDismissRequest = onDismiss,
        onConfirmed = { openExternalUrl(ctx, Links.LICENSE) },
        confirmButtonText = stringResource(R.string.license_view_full),
        cancelButtonText = stringResource(R.string.dialog_close),
        scrollContent = true,
        title = { Text(stringResource(R.string.license_credits_title)) },
        content = {
            Text(
                text = stringResource(R.string.license_credits_body),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
    )
}

@Composable
private fun SaveLogCardRow() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.use { os ->
                os.writer().use { writer ->
                    val logcat = Runtime.getRuntime().exec("logcat -d -b all *:W").inputStream.use { it.reader().readText() }
                    val internal = Log.getLog().joinToString("\n")
                    writer.write(logcat + "\n\n" + internal)
                }
            }
        }
    }
    KeyVnSettingsRow(
        title = stringResource(R.string.save_log),
        iconRes = R.drawable.ic_settings_about_log,
        onClick = {
            val date = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Calendar.getInstance().time)
            val intent = IntentUtils.getResolvableTypeIntent(ctx, "text/plain")
                .setAction(Intent.ACTION_CREATE_DOCUMENT)
                .putExtra(
                    Intent.EXTRA_TITLE,
                    ctx.getString(R.string.english_ime_name).replace(" ", "_") + "_log_$date.txt"
                )
            launcher.launch(intent)
        },
        trailing = { NextScreenIcon() },
    )
}

private fun openExternalUrl(ctx: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
        ctx.startActivity(intent)
    }
}

fun createAboutSettings(context: Context) = listOf(
    Setting(context, SettingsWithoutKey.CHECK_FOR_UPDATES, R.string.check_for_updates_title) {
        CheckForUpdatesPreference()
    },
    Setting(context, SettingsWithoutKey.PRIVACY_POLICY, R.string.privacy_policy_title, R.string.privacy_policy_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            description = setting.description,
            onClick = { showDialog = true },
            icon = R.drawable.ic_settings_about
        )
        if (showDialog) PrivacyPolicyDialog { showDialog = false }
    },
    Setting(context, SettingsWithoutKey.LICENSE, R.string.license_credits_title, R.string.license_credits_summary) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            description = setting.description,
            onClick = { showDialog = true },
            icon = R.drawable.ic_settings_about_license
        )
        if (showDialog) LicenseAndCreditsDialog { showDialog = false }
    },
    Setting(context, SettingsWithoutKey.GITHUB, R.string.about_github_link, R.string.about_github_subtitle) { setting ->
        val ctx = LocalContext.current
        Preference(
            name = setting.title,
            description = setting.description,
            onClick = { openExternalUrl(ctx, Links.GITHUB) },
            icon = R.drawable.ic_settings_about_github
        )
    },
    Setting(context, SettingsWithoutKey.SAVE_LOG, R.string.save_log) { setting ->
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            scope.launch(Dispatchers.IO) {
                ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.use { os ->
                    os.writer().use { writer ->
                        val logcat = Runtime.getRuntime().exec("logcat -d -b all *:W").inputStream.use { it.reader().readText() }
                        val internal = Log.getLog().joinToString("\n")
                        writer.write(logcat + "\n\n" + internal)
                    }
                }
            }
        }
        Preference(
            name = setting.title,
            description = setting.description,
            onClick = {
                val date = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Calendar.getInstance().time)
                val intent = IntentUtils.getResolvableTypeIntent(ctx, "text/plain")
                    .setAction(Intent.ACTION_CREATE_DOCUMENT)
                    .putExtra(
                        Intent.EXTRA_TITLE,
                        ctx.getString(R.string.english_ime_name)
                            .replace(" ", "_") + "_log_$date.txt"
                    )
                launcher.launch(intent)
            },
            icon = R.drawable.ic_settings_about_log
        )
    },
)

@Preview
@Composable
private fun Preview() {
    SettingsActivity.settingsContainer = SettingsContainer(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AboutScreen { }
        }
    }
}
