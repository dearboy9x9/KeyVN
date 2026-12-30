// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun KeyVnSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.secondary,
        modifier = modifier.padding(
            start = KeyVnDesign.Space16,
            end = KeyVnDesign.Space16,
            top = KeyVnDesign.Space16,
            bottom = KeyVnDesign.Space8,
        ),
    )
}

@Composable
fun KeyVnCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = KeyVnDesign.CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(KeyVnDesign.CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(KeyVnDesign.Space4),
            content = content,
        )
    }
}

@Composable
fun KeyVnCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = KeyVnDesign.Space12),
        thickness = KeyVnDesign.HairlineBorder,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
    )
}

@Composable
fun KeyVnIconBadge(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    iconTint: Color = MaterialTheme.colorScheme.primary,
) {
    Box(
        modifier = modifier
            .size(KeyVnDesign.IconBadgeSize)
            .clip(KeyVnDesign.IconBadgeShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(KeyVnDesign.IconSize),
        )
    }
}

@Composable
fun KeyVnSettingsRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes iconRes: Int? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    iconContainerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val semanticLabel = if (subtitle.isNullOrBlank()) title else "$title, $subtitle"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(KeyVnDesign.InnerControlShape)
            .semantics(mergeDescendants = true) {
                contentDescription = semanticLabel
                role = Role.Button
            }
            .clickable(onClick = onClick)
            .heightIn(min = KeyVnDesign.MinTouchTarget)
            .padding(horizontal = KeyVnDesign.Space8, vertical = KeyVnDesign.Space8),
        horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            KeyVnIconBadge(
                iconRes = iconRes,
                contentDescription = null,
                containerColor = iconContainerColor,
                iconTint = iconTint,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space8),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}

@Composable
fun KeyVnSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes iconRes: Int? = null,
) {
    val semanticLabel = if (subtitle.isNullOrBlank()) title else "$title, $subtitle"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(KeyVnDesign.InnerControlShape)
            .semantics(mergeDescendants = true) {
                contentDescription = semanticLabel
                role = Role.Switch
            }
            .clickable { onCheckedChange(!checked) }
            .heightIn(min = KeyVnDesign.MinTouchTarget)
            .padding(horizontal = KeyVnDesign.Space8, vertical = KeyVnDesign.Space8),
        horizontalArrangement = Arrangement.spacedBy(KeyVnDesign.Space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            KeyVnIconBadge(iconRes = iconRes, contentDescription = null)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

/**
 * Sliding pill tab control following KeyVN Motion & Concentric Radius spec:
 * - Outer height 48.dp, outer radius 16.dp, inner padding 4.dp, pill radius 12.dp
 * - Active pill: solid primary (#2563EB) + onPrimary text
 * - Trigger: 0.96f press scale + haptic feedback
 * - Settle: spring(0.82f, MediumLow), reduced motion -> clean crossfade
 */
@Composable
fun KeyVnSlidingPillTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val ctx = LocalContext.current
    val reducedMotion = remember(ctx) { KeyVnDesign.isReducedMotion(ctx) }
    val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .height(KeyVnDesign.SlidingTabHeight)
            .clip(KeyVnDesign.TabOuterShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outlineVariant, KeyVnDesign.TabOuterShape)
            .padding(KeyVnDesign.TabInnerPadding),
    ) {
        val segmentWidth = maxWidth / options.size
        val targetOffset = segmentWidth * safeIndex
        val pillOffset by animateDpAsState(
            targetValue = targetOffset,
            animationSpec = if (reducedMotion) snap() else KeyVnDesign.slidingTabSpring(),
            label = "slidingPillOffset",
        )

        Box(
            modifier = Modifier
                .offset(x = pillOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(KeyVnDesign.TabPillShape)
                .background(MaterialTheme.colorScheme.primary),
        )

        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { index, label ->
                SlidingTabItem(
                    label = label,
                    isSelected = index == safeIndex,
                    reducedMotion = reducedMotion,
                    onClick = { onSelected(index) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun SlidingTabItem(
    label: String,
    isSelected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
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
        label = "tabPressScale",
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = if (reducedMotion) 80 else 180),
        label = "tabTextColor",
    )
    Box(
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(KeyVnDesign.TabPillShape)
            .semantics {
                contentDescription = label
                role = Role.Tab
                selected = isSelected
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = KeyVnDesign.Space8),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Option chip with 40.dp visual pill (12.dp radius) inside a 48.dp minimum touch target container.
 */
@Composable
fun KeyVnOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val reducedMotion = remember(ctx) { KeyVnDesign.isReducedMotion(ctx) }
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    LaunchedEffect(isPressed) {
        if (isPressed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) KeyVnDesign.PressScale else 1f,
        animationSpec = KeyVnDesign.pressScaleSpring(),
        label = "chipPressScale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = tween(durationMillis = if (reducedMotion) 80 else 180),
        label = "chipBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(durationMillis = if (reducedMotion) 80 else 180),
        label = "chipFg",
    )

    Box(
        modifier = modifier
            .heightIn(min = KeyVnDesign.MinTouchTarget)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .semantics {
                contentDescription = label
                role = Role.RadioButton
                this.selected = selected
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
                .fillMaxWidth()
                .heightIn(min = KeyVnDesign.OptionChipVisualHeight)
                .clip(KeyVnDesign.ChipShape)
                .background(bgColor)
                .then(
                    if (selected) Modifier
                    else Modifier.border(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outlineVariant, KeyVnDesign.ChipShape)
                )
                .padding(horizontal = KeyVnDesign.Space12, vertical = KeyVnDesign.Space8),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun KeyVnPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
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
        label = "primaryBtnScale",
    )
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = KeyVnDesign.ButtonShape,
        contentPadding = PaddingValues(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space8),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = modifier
            .heightIn(min = KeyVnDesign.PrimaryCtaHeight)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .semantics { contentDescription = text },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun KeyVnSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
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
        label = "secondaryBtnScale",
    )
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = KeyVnDesign.ButtonShape,
        border = BorderStroke(KeyVnDesign.HairlineBorder, MaterialTheme.colorScheme.outline),
        contentPadding = PaddingValues(horizontal = KeyVnDesign.Space16, vertical = KeyVnDesign.Space8),
        modifier = modifier
            .heightIn(min = KeyVnDesign.PrimaryCtaHeight)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .semantics { contentDescription = text },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
