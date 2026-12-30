// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.BackButton
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.ui.KeyVnCard
import helium314.keyboard.settings.ui.KeyVnCardDivider
import helium314.keyboard.settings.ui.KeyVnDesign
import helium314.keyboard.settings.ui.KeyVnOptionChip
import helium314.keyboard.settings.ui.KeyVnPrimaryButton
import helium314.keyboard.settings.ui.KeyVnSecondaryButton
import helium314.keyboard.settings.ui.KeyVnSlidingPillTabs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyboardLivePreviewScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val systemDark = isSystemInDarkTheme()
    val initialDraft = remember { KeyboardPreviewDraft.fromPreferences(prefs) }
    var draft by remember { mutableStateOf(initialDraft) }
    var layoutTabIndex by rememberSaveable { mutableIntStateOf(0) } // 0 = QWERTY, 1 = 123
    var themeTabIndex by rememberSaveable { mutableIntStateOf(if (systemDark) 1 else 0) } // 0 = Light, 1 = Dark

    val cancelAndExit: () -> Unit = { onClickBack() }
    BackHandler(onBack = cancelAndExit)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.live_preview_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { BackButton(onClick = cancelAndExit) },
                actions = {
                    LivePreviewResetTopBarAction(
                        enabled = !draft.isSameAs(KeyboardPreviewDraft.defaults()),
                        onClick = { draft = KeyboardPreviewDraft.defaults() },
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            )
        },
        bottomBar = {
            LivePreviewBottomActionBar(
                onCancel = cancelAndExit,
                onSave = {
                    draft.saveToPreferences(prefs)
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                    (ctx.getActivity() as? SettingsActivity)?.prefChanged()
                    Toast.makeText(ctx, R.string.live_preview_saved_toast, Toast.LENGTH_SHORT).show()
                    onClickBack()
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space8),
            ) {
                LivePreviewStageCard(
                    draft = draft,
                    isSymbols = layoutTabIndex == 1,
                    isDarkPreview = themeTabIndex == 1,
                    layoutTabIndex = layoutTabIndex,
                    themeTabIndex = themeTabIndex,
                    onLayoutTabSelected = { layoutTabIndex = it },
                    onThemeTabSelected = { themeTabIndex = it },
                )
            }

            HorizontalDivider(
                thickness = KeyVnDesign.HairlineBorder,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space12),
                verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
            ) {
                LivePreviewSlidersCard(
                    draft = draft,
                    onDraftChanged = { draft = it },
                )

                LivePreviewKeyShapeCard(
                    selectedShape = draft.keyShape,
                    onSelectShape = { draft = draft.copy(keyShape = it) },
                )

                Spacer(Modifier.height(KeyVnDesign.Space4))
            }
        }
    }
}

@Composable
private fun LivePreviewResetTopBarAction(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val reducedMotion = remember(ctx) { KeyVnDesign.isReducedMotion(ctx) }
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    LaunchedEffect(isPressed) {
        if (isPressed && enabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) KeyVnDesign.PressScale else 1f,
        animationSpec = KeyVnDesign.pressScaleSpring(),
        label = "resetActionScale",
    )
    val fullResetDesc = stringResource(R.string.live_preview_reset)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = Modifier
            .padding(end = KeyVnDesign.Space4)
            .defaultMinSize(minWidth = KeyVnDesign.MinTouchTarget, minHeight = KeyVnDesign.MinTouchTarget)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .semantics { contentDescription = fullResetDesc },
    ) {
        Text(
            text = stringResource(R.string.live_preview_reset_short),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun LivePreviewStageCard(
    draft: KeyboardPreviewDraft,
    isSymbols: Boolean,
    isDarkPreview: Boolean,
    layoutTabIndex: Int,
    themeTabIndex: Int,
    onLayoutTabSelected: (Int) -> Unit,
    onThemeTabSelected: (Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = KeyVnDesign.CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = KeyVnDesign.PreviewShadowElevation,
    ) {
        Column(
            modifier = Modifier.padding(KeyVnDesign.Space12),
            verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
            ) {
                KeyVnSlidingPillTabs(
                    options = listOf(
                        stringResource(R.string.live_preview_tab_qwerty),
                        stringResource(R.string.live_preview_tab_symbols),
                    ),
                    selectedIndex = layoutTabIndex,
                    onSelected = onLayoutTabSelected,
                    modifier = Modifier.weight(1f),
                )
                KeyVnSlidingPillTabs(
                    options = listOf(
                        stringResource(R.string.live_preview_tab_light),
                        stringResource(R.string.live_preview_tab_dark),
                    ),
                    selectedIndex = themeTabIndex,
                    onSelected = onThemeTabSelected,
                    modifier = Modifier.weight(1f),
                )
            }

            LiveKeyboardPreviewViewport(
                draft = draft,
                isSymbols = isSymbols,
                isDarkPreview = isDarkPreview,
            )
        }
    }
}

@Composable
private fun LiveKeyboardPreviewViewport(
    draft: KeyboardPreviewDraft,
    isSymbols: Boolean,
    isDarkPreview: Boolean,
) {
    val ctx = LocalContext.current
    val reducedMotion = remember(ctx) { KeyVnDesign.isReducedMotion(ctx) }
    val resizeSpec = if (reducedMotion) snap<Dp>() else KeyVnDesign.layoutResizeSpring()

    // Anchored at bottom edge: height and bottom padding expand upward from bottom
    val targetKbHeight = (146f * draft.heightScale).dp.coerceIn(100.dp, 192.dp)
    val targetBottomInset = (6.8f * draft.bottomPaddingScale).dp.coerceIn(0.dp, 34.dp)
    val targetKeyGap = (3.5f * draft.keyGapScale).dp.coerceIn(1.5.dp, 8.dp)
    val targetCornerRadius = when (draft.keyShape) {
        KeyShapePreset.CLASSIC -> 6.dp
        KeyShapePreset.ROUNDED -> 11.dp
        KeyShapePreset.BORDERLESS -> 4.dp
    }

    val animatedKbHeight by animateDpAsState(targetKbHeight, resizeSpec, label = "kbHeight")
    val animatedBottomInset by animateDpAsState(targetBottomInset, resizeSpec, label = "kbBottom")
    val animatedKeyGap by animateDpAsState(targetKeyGap, resizeSpec, label = "kbGap")
    val animatedCorner by animateDpAsState(targetCornerRadius, resizeSpec, label = "kbCorner")

    val stageBg by animateColorAsState(
        targetValue = if (isDarkPreview) Color(0xFF0E1420) else Color(0xFFEEF2F8),
        animationSpec = tween(if (reducedMotion) 60 else 180),
        label = "stageBg",
    )
    val kbBg by animateColorAsState(
        targetValue = if (isDarkPreview) Color(0xFF1C1C1E) else Color(0xFFD1D4D9),
        animationSpec = tween(if (reducedMotion) 60 else 180),
        label = "kbBg",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(238.dp)
            .clip(KeyVnDesign.InnerControlShape)
            .background(stageBg)
            .border(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outlineVariant, KeyVnDesign.InnerControlShape),
    ) {
        Text(
            text = stringResource(R.string.live_preview_chat_hint),
            style = MaterialTheme.typography.labelSmall,
            color = if (isDarkPreview) Color(0xFF94A3B8) else Color(0xFF475569),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = KeyVnDesign.Space8, start = KeyVnDesign.Space12, end = KeyVnDesign.Space12),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(kbBg),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(animatedKbHeight)
                    .padding(horizontal = KeyVnDesign.Space4, vertical = KeyVnDesign.Space4),
            ) {
                Crossfade(
                    targetState = isSymbols,
                    animationSpec = tween(if (reducedMotion) 60 else 160),
                    label = "layoutSwitch",
                ) { symbols ->
                    PreviewKeyGrid(
                        isSymbols = symbols,
                        isDark = isDarkPreview,
                        hasBorders = draft.keyShape.keyBorders,
                        keyGap = animatedKeyGap,
                        keyCornerRadius = animatedCorner,
                        fontScale = draft.fontScale,
                    )
                }
            }

            if (animatedBottomInset > 0.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(animatedBottomInset)
                        .background(KeyVnDesign.BrandBlue.copy(alpha = if (isDarkPreview) 0.18f else 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (animatedBottomInset >= 14.dp) {
                        Text(
                            text = stringResource(R.string.live_preview_bottom_inset_label, draft.estimatedBottomPaddingDp),
                            style = MaterialTheme.typography.labelSmall.merge(KeyVnDesign.TabularNumStyle),
                            color = if (isDarkPreview) Color(0xFFBFDBFE) else Color(0xFF1E3A8A),
                            maxLines = 1,
                        )
                    }
                }
            }

            // System gesture pill bar anchor at very bottom
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(72.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isDarkPreview) Color(0x66FFFFFF) else Color(0x550F172A)),
                )
            }
        }
    }
}

@Composable
private fun PreviewKeyGrid(
    isSymbols: Boolean,
    isDark: Boolean,
    hasBorders: Boolean,
    keyGap: Dp,
    keyCornerRadius: Dp,
    fontScale: Float,
) {
    val row1 = if (isSymbols) SYMBOLS_ROW_1 else QWERTY_ROW_1
    val row2 = if (isSymbols) SYMBOLS_ROW_2 else QWERTY_ROW_2
    val row3 = if (isSymbols) SYMBOLS_ROW_3 else QWERTY_ROW_3
    val switchLabel = if (isSymbols) "ABC" else "123"
    val spaceLabel = stringResource(R.string.live_preview_space_label)

    val normalKeyBg = when {
        !hasBorders -> Color.Transparent
        isDark -> Color(0xFF48484A)
        else -> Color(0xFFFFFFFF)
    }
    val funcKeyBg = when {
        !hasBorders -> Color.Transparent
        isDark -> Color(0xFF2C2C2E)
        else -> Color(0xFFACB3BF)
    }
    val keyTextColor = if (isDark) Color(0xFFFFFFFF) else Color(0xFF0F172A)
    val labelSp = (13.5f * fontScale).coerceIn(10f, 18f).sp
    val funcLabelSp = (11.5f * fontScale).coerceIn(9f, 14f).sp
    val shape = RoundedCornerShape(keyCornerRadius)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(keyGap),
    ) {
        PreviewKeyRow(
            labels = row1,
            bgColor = normalKeyBg,
            textColor = keyTextColor,
            keyGap = keyGap,
            shape = shape,
            fontSize = labelSp,
            modifier = Modifier.weight(1f),
        )
        PreviewKeyRow(
            labels = row2,
            bgColor = normalKeyBg,
            textColor = keyTextColor,
            keyGap = keyGap,
            shape = shape,
            fontSize = labelSp,
            horizontalInset = if (isSymbols) 0.dp else 12.dp,
            modifier = Modifier.weight(1f),
        )
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(keyGap),
        ) {
            PreviewKeyCap(
                label = if (isSymbols) "#+=" else "⇧",
                bgColor = funcKeyBg,
                textColor = keyTextColor,
                shape = shape,
                fontSize = funcLabelSp,
                modifier = Modifier.weight(1.4f).fillMaxHeight(),
            )
            row3.forEach { key ->
                PreviewKeyCap(
                    label = key,
                    bgColor = normalKeyBg,
                    textColor = keyTextColor,
                    shape = shape,
                    fontSize = labelSp,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
            PreviewKeyCap(
                label = "⌫",
                bgColor = funcKeyBg,
                textColor = keyTextColor,
                shape = shape,
                fontSize = funcLabelSp,
                modifier = Modifier.weight(1.4f).fillMaxHeight(),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(keyGap),
        ) {
            PreviewKeyCap(
                label = switchLabel,
                bgColor = funcKeyBg,
                textColor = keyTextColor,
                shape = shape,
                fontSize = funcLabelSp,
                modifier = Modifier.weight(1.5f).fillMaxHeight(),
            )
            PreviewKeyCap(
                label = ",",
                bgColor = funcKeyBg,
                textColor = keyTextColor,
                shape = shape,
                fontSize = labelSp,
                modifier = Modifier.weight(0.9f).fillMaxHeight(),
            )
            PreviewKeyCap(
                label = spaceLabel,
                bgColor = normalKeyBg,
                textColor = keyTextColor.copy(alpha = 0.78f),
                shape = shape,
                fontSize = funcLabelSp,
                modifier = Modifier.weight(4.4f).fillMaxHeight(),
            )
            PreviewKeyCap(
                label = ".",
                bgColor = funcKeyBg,
                textColor = keyTextColor,
                shape = shape,
                fontSize = labelSp,
                modifier = Modifier.weight(0.9f).fillMaxHeight(),
            )
            PreviewKeyCap(
                label = "↵",
                bgColor = KeyVnDesign.BrandBlue,
                textColor = Color.White,
                shape = shape,
                fontSize = funcLabelSp,
                modifier = Modifier.weight(1.7f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun PreviewKeyRow(
    labels: List<String>,
    bgColor: Color,
    textColor: Color,
    keyGap: Dp,
    shape: RoundedCornerShape,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    horizontalInset: Dp = 0.dp,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset),
        horizontalArrangement = Arrangement.spacedBy(keyGap),
    ) {
        labels.forEach { label ->
            PreviewKeyCap(
                label = label,
                bgColor = bgColor,
                textColor = textColor,
                shape = shape,
                fontSize = fontSize,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun PreviewKeyCap(
    label: String,
    bgColor: Color,
    textColor: Color,
    shape: RoundedCornerShape,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun LivePreviewSlidersCard(
    draft: KeyboardPreviewDraft,
    onDraftChanged: (KeyboardPreviewDraft) -> Unit,
) {
    KeyVnCard {
        LivePreviewSliderItem(
            title = stringResource(R.string.live_preview_height_title),
            metricText = stringResource(R.string.live_preview_metric_pct_dp, draft.heightPercent, draft.estimatedHeightDp),
            value = draft.heightScale,
            valueRange = KeyboardPreviewDraft.MIN_HEIGHT_SCALE..KeyboardPreviewDraft.MAX_HEIGHT_SCALE,
            onValueChange = { onDraftChanged(draft.copy(heightScale = it)) },
        )
        KeyVnCardDivider()
        LivePreviewSliderItem(
            title = stringResource(R.string.live_preview_bottom_padding_title),
            metricText = stringResource(R.string.live_preview_metric_dp, draft.estimatedBottomPaddingDp),
            value = draft.bottomPaddingScale,
            valueRange = KeyboardPreviewDraft.MIN_BOTTOM_PADDING_SCALE..KeyboardPreviewDraft.MAX_BOTTOM_PADDING_SCALE,
            onValueChange = { onDraftChanged(draft.copy(bottomPaddingScale = it)) },
        )
        KeyVnCardDivider()
        LivePreviewSliderItem(
            title = stringResource(R.string.live_preview_key_gap_title),
            metricText = stringResource(R.string.live_preview_metric_pct, draft.keyGapPercent),
            value = draft.keyGapScale,
            valueRange = KeyboardPreviewDraft.MIN_KEY_GAP_SCALE..KeyboardPreviewDraft.MAX_KEY_GAP_SCALE,
            onValueChange = { onDraftChanged(draft.copy(keyGapScale = it)) },
        )
        KeyVnCardDivider()
        LivePreviewSliderItem(
            title = stringResource(R.string.live_preview_font_scale_title),
            metricText = stringResource(R.string.live_preview_metric_pct, draft.fontScalePercent),
            value = draft.fontScale,
            valueRange = KeyboardPreviewDraft.MIN_FONT_SCALE..KeyboardPreviewDraft.MAX_FONT_SCALE,
            onValueChange = { onDraftChanged(draft.copy(fontScale = it)) },
        )
    }
}

@Composable
private fun LivePreviewSliderItem(
    title: String,
    metricText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = KeyVnDesign.Space8, vertical = KeyVnDesign.Space4),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(KeyVnDesign.Space8))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = KeyVnDesign.Space8, vertical = KeyVnDesign.Space4),
            ) {
                Text(
                    text = metricText,
                    style = MaterialTheme.typography.labelMedium.merge(KeyVnDesign.TabularNumStyle),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "$title: $metricText" },
        )
    }
}

@Composable
private fun LivePreviewKeyShapeCard(
    selectedShape: KeyShapePreset,
    onSelectShape: (KeyShapePreset) -> Unit,
) {
    KeyVnCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KeyVnDesign.Space8),
            verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
        ) {
            Text(
                text = stringResource(R.string.live_preview_key_shape_title),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
            ) {
                KeyVnOptionChip(
                    label = stringResource(R.string.live_preview_shape_default),
                    selected = selectedShape == KeyShapePreset.CLASSIC,
                    onClick = { onSelectShape(KeyShapePreset.CLASSIC) },
                    modifier = Modifier.weight(1f),
                )
                KeyVnOptionChip(
                    label = stringResource(R.string.live_preview_shape_rounded),
                    selected = selectedShape == KeyShapePreset.ROUNDED,
                    onClick = { onSelectShape(KeyShapePreset.ROUNDED) },
                    modifier = Modifier.weight(1f),
                )
                KeyVnOptionChip(
                    label = stringResource(R.string.live_preview_shape_flat),
                    selected = selectedShape == KeyShapePreset.BORDERLESS,
                    onClick = { onSelectShape(KeyShapePreset.BORDERLESS) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun LivePreviewBottomActionBar(
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = KeyVnDesign.PreviewShadowElevation,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = KeyVnDesign.HairlineBorder, color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space12),
                horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
            ) {
                KeyVnSecondaryButton(
                    text = stringResource(R.string.live_preview_cancel),
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                )
                KeyVnPrimaryButton(
                    text = stringResource(R.string.live_preview_save),
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private val QWERTY_ROW_1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
private val QWERTY_ROW_2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
private val QWERTY_ROW_3 = listOf("z", "x", "c", "v", "b", "n", "m")

private val SYMBOLS_ROW_1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val SYMBOLS_ROW_2 = listOf("-", "/", ":", ";", "(", ")", "₫", "&", "@", "\"")
private val SYMBOLS_ROW_3 = listOf(".", ",", "?", "!", "'", "+", "=")

@Preview
@Composable
private fun LivePreviewDarkPreview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        KeyboardLivePreviewScreen(onClickBack = {})
    }
}
