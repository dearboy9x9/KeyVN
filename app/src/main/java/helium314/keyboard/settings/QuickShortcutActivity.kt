// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.ui.KeyVnDesign
import helium314.keyboard.settings.ui.KeyVnPrimaryButton
import helium314.keyboard.settings.ui.KeyVnSecondaryButton
import helium314.keyboard.viettelex.PersonalShortcutExpander
import helium314.keyboard.viettelex.PersonalShortcutExpander.ShortcutEntry
import helium314.keyboard.viettelex.PersonalShortcutExpander.ShortcutValidationError
import helium314.keyboard.viettelex.PersonalShortcutExpander.UpsertResult

/**
 * Lightweight translucent bottom-sheet Activity launched from the keyboard Toolbar
 * to add or update personal shortcuts on the fly without leaving the active chat app.
 */
class QuickShortcutActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SettingsLocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suppressActivityTransition(isOpen = true)
        enableEdgeToEdge()

        val initialShortcut = intent?.getStringExtra(EXTRA_INITIAL_SHORTCUT).orEmpty()
        val initialExpansion = intent?.getStringExtra(EXTRA_INITIAL_EXPANSION).orEmpty()
        val focusExpansion = intent?.getBooleanExtra(EXTRA_FOCUS_EXPANSION, false) ?: false

        // Trigger background refresh in case dictionary changed externally
        PersonalShortcutExpander.refreshIfNeeded(this)

        val uiLanguage = SettingsLocaleHelper.getLanguage(prefs())
        val localizedContext = SettingsLocaleHelper.wrapActivityContext(this, uiLanguage)

        setContent {
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalResources provides localizedContext.resources,
            ) {
                Theme {
                    QuickShortcutBottomSheet(
                        initialShortcut = initialShortcut,
                        initialExpansion = initialExpansion,
                        initialFocusExpansion = focusExpansion,
                        onDismiss = ::finishSheet,
                        onSaveSuccess = { savedEntry, wasUpdate ->
                            val toastText = if (wasUpdate) {
                                localizedContext.getString(
                                    R.string.quick_shortcut_updated_toast,
                                    savedEntry.shortcut,
                                    savedEntry.expansion,
                                )
                            } else {
                                localizedContext.getString(
                                    R.string.quick_shortcut_saved_toast,
                                    savedEntry.shortcut,
                                    savedEntry.expansion,
                                )
                            }
                            Toast.makeText(applicationContext, toastText, Toast.LENGTH_SHORT).show()
                            finishSheet()
                        },
                        onSaveFailure = {
                            Toast.makeText(
                                applicationContext,
                                localizedContext.getString(R.string.quick_shortcut_save_failed_toast),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                }
            }
        }
    }

    private fun finishSheet() {
        if (!isFinishing) {
            finish()
            suppressActivityTransition(isOpen = false)
        }
    }

    @Suppress("DEPRECATION")
    private fun suppressActivityTransition(isOpen: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (isOpen) OVERRIDE_TRANSITION_OPEN else OVERRIDE_TRANSITION_CLOSE
            overrideActivityTransition(type, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        private const val EXTRA_INITIAL_SHORTCUT = "extra_initial_shortcut"
        private const val EXTRA_INITIAL_EXPANSION = "extra_initial_expansion"
        private const val EXTRA_FOCUS_EXPANSION = "extra_focus_expansion"

        @JvmStatic
        fun createLaunchIntent(
            context: Context,
            initialShortcut: String,
            initialExpansion: String,
            focusExpansion: Boolean,
        ): Intent = Intent(context, QuickShortcutActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(EXTRA_INITIAL_SHORTCUT, initialShortcut)
            putExtra(EXTRA_INITIAL_EXPANSION, initialExpansion)
            putExtra(EXTRA_FOCUS_EXPANSION, focusExpansion)
        }
    }
}

@Composable
private fun QuickShortcutBottomSheet(
    initialShortcut: String,
    initialExpansion: String,
    initialFocusExpansion: Boolean,
    onDismiss: () -> Unit,
    onSaveSuccess: (ShortcutEntry, Boolean) -> Unit,
    onSaveFailure: () -> Unit,
) {
    val ctx = LocalContext.current
    val reducedMotion = remember(ctx) { KeyVnDesign.isReducedMotion(ctx) }
    var visible by remember { mutableStateOf(false) }

    var shortcutText by remember { mutableStateOf(initialShortcut) }
    var expansionText by remember { mutableStateOf(initialExpansion) }
    var validationError by remember { mutableStateOf<ShortcutValidationError?>(null) }

    val existingMatch = remember(shortcutText) {
        PersonalShortcutExpander.findExisting(shortcutText)
    }
    val recentShortcuts = remember {
        PersonalShortcutExpander.getRecentShortcuts(ctx, limit = 5)
    }

    val shortcutFocus = remember { FocusRequester() }
    val expansionFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        visible = true
        if (initialFocusExpansion) {
            expansionFocus.requestFocus()
        } else {
            shortcutFocus.requestFocus()
        }
    }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (visible) 0.44f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 60 else 180),
        label = "quickShortcutScrimAlpha",
    )
    val sheetOffsetY by animateDpAsState(
        targetValue = if (visible) 0.dp else 44.dp,
        animationSpec = if (reducedMotion) snap() else KeyVnDesign.layoutResizeSpring(),
        label = "quickShortcutSheetOffsetY",
    )

    val submit: () -> Unit = {
        when (val result = PersonalShortcutExpander.upsertShortcut(ctx, shortcutText, expansionText)) {
            is UpsertResult.Invalid -> {
                validationError = result.error
            }
            is UpsertResult.Saved -> {
                validationError = null
                onSaveSuccess(result.entry, result.wasUpdate)
            }
            is UpsertResult.Failure -> {
                onSaveFailure()
            }
        }
    }

    val sheetShape = RoundedCornerShape(
        topStart = KeyVnDesign.CardRadius,
        topEnd = KeyVnDesign.CardRadius,
    )
    val sheetInsets = WindowInsets.ime
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .windowInsetsPadding(sheetInsets)
                .offset(y = sheetOffsetY)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            shape = sheetShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space12),
                verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )

                QuickShortcutHeader(onClose = onDismiss)

                val shortcutErrorText = validationError?.let { error ->
                    when (error) {
                        ShortcutValidationError.EMPTY_SHORTCUT ->
                            stringResource(R.string.quick_shortcut_error_empty_shortcut)
                        ShortcutValidationError.SHORTCUT_HAS_WHITESPACE ->
                            stringResource(R.string.quick_shortcut_error_whitespace)
                        ShortcutValidationError.SHORTCUT_TOO_LONG ->
                            stringResource(R.string.quick_shortcut_error_shortcut_too_long)
                        else -> null
                    }
                }
                val expansionErrorText = validationError?.let { error ->
                    when (error) {
                        ShortcutValidationError.EMPTY_EXPANSION ->
                            stringResource(R.string.quick_shortcut_error_empty_expansion)
                        ShortcutValidationError.EXPANSION_TOO_LONG ->
                            stringResource(R.string.quick_shortcut_error_expansion_too_long)
                        ShortcutValidationError.SAME_AS_SHORTCUT ->
                            stringResource(R.string.quick_shortcut_error_same)
                        else -> null
                    }
                }

                OutlinedTextField(
                    value = shortcutText,
                    onValueChange = {
                        shortcutText = it
                        validationError = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(shortcutFocus),
                    shape = KeyVnDesign.InnerControlShape,
                    singleLine = true,
                    isError = shortcutErrorText != null,
                    label = { Text(stringResource(R.string.quick_shortcut_field_shortcut_label)) },
                    placeholder = { Text(stringResource(R.string.quick_shortcut_field_shortcut_hint)) },
                    supportingText = shortcutErrorText?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { expansionFocus.requestFocus() }),
                )

                if (existingMatch != null) {
                    ExistingShortcutNotice(existingExpansion = existingMatch.expansion)
                }

                OutlinedTextField(
                    value = expansionText,
                    onValueChange = {
                        expansionText = it
                        validationError = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(expansionFocus),
                    shape = KeyVnDesign.InnerControlShape,
                    minLines = 1,
                    maxLines = 3,
                    isError = expansionErrorText != null,
                    label = { Text(stringResource(R.string.quick_shortcut_field_expansion_label)) },
                    placeholder = { Text(stringResource(R.string.quick_shortcut_field_expansion_hint)) },
                    supportingText = expansionErrorText?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )

                if (recentShortcuts.isNotEmpty()) {
                    RecentShortcutsRow(
                        entries = recentShortcuts,
                        reducedMotion = reducedMotion,
                        onPick = { picked ->
                            shortcutText = picked.shortcut
                            expansionText = picked.expansion
                            validationError = null
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
                ) {
                    KeyVnSecondaryButton(
                        text = stringResource(R.string.quick_shortcut_action_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    KeyVnPrimaryButton(
                        text = stringResource(
                            if (existingMatch != null) R.string.quick_shortcut_action_update
                            else R.string.quick_shortcut_action_save
                        ),
                        onClick = submit,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(KeyVnDesign.Space4))
            }
        }
    }
}

@Composable
private fun QuickShortcutHeader(onClose: () -> Unit) {
    val closeDesc = stringResource(R.string.quick_shortcut_close_desc)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
    ) {
        Box(
            modifier = Modifier
                .size(KeyVnDesign.IconBadgeSize)
                .clip(KeyVnDesign.IconBadgeShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_quick_shortcut),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(KeyVnDesign.IconSize),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.quick_shortcut_sheet_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.quick_shortcut_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.sizeIn(
                minWidth = KeyVnDesign.MinTouchTarget,
                minHeight = KeyVnDesign.MinTouchTarget,
            ),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = closeDesc,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ExistingShortcutNotice(existingExpansion: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = KeyVnDesign.InnerControlShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Text(
            text = stringResource(R.string.quick_shortcut_existing_notice, existingExpansion),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = KeyVnDesign.Space12, vertical = KeyVnDesign.Space8),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecentShortcutsRow(
    entries: List<ShortcutEntry>,
    reducedMotion: Boolean,
    onPick: (ShortcutEntry) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space4)) {
        Text(
            text = stringResource(R.string.quick_shortcut_recent_label),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
        ) {
            entries.forEach { entry ->
                RecentShortcutChip(
                    entry = entry,
                    reducedMotion = reducedMotion,
                    onClick = { onPick(entry) },
                )
            }
        }
    }
}

@Composable
private fun RecentShortcutChip(
    entry: ShortcutEntry,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    LaunchedEffect(isPressed) {
        if (isPressed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) KeyVnDesign.PressScale else 1f,
        animationSpec = KeyVnDesign.pressScaleSpring(),
        label = "recentChipPressScale",
    )
    val label = "${entry.shortcut} → ${entry.expansion}"
    Box(
        modifier = Modifier
            .heightIn(min = KeyVnDesign.MinTouchTarget)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = KeyVnDesign.OptionChipVisualHeight)
                .clip(KeyVnDesign.ChipShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outlineVariant, KeyVnDesign.ChipShape)
                .padding(horizontal = KeyVnDesign.Space12, vertical = KeyVnDesign.Space8),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
