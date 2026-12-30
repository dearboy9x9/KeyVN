// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.ui

import android.content.Context
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Single Source of Truth for KeyVN Settings UI tokens.
 * Follows 4dp/8dp grid, concentric corner radii (outer = inner + padding),
 * 48dp minimum touch targets, and KeyVN brand blue (#2563EB).
 */
object KeyVnDesign {
    val BrandBlue = Color(0xFF2563EB)

    // 4dp / 8dp spacing grid
    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space20 = 20.dp
    val Space24 = 24.dp

    // Concentric radii: outerRadius = innerRadius + innerPadding
    // Card (20.dp) = InnerControl (12.dp) + CardInnerPadding (8.dp)
    val CardRadius = 20.dp
    val CardInnerPadding = 8.dp
    val InnerControlRadius = 12.dp

    // Sliding Tabs: TabOuter (16.dp) = TabPill (12.dp) + TabInnerPadding (4.dp)
    val TabOuterRadius = 16.dp
    val TabInnerPadding = 4.dp
    val TabPillRadius = 12.dp

    // Shapes
    val CardShape = RoundedCornerShape(CardRadius)
    val InnerControlShape = RoundedCornerShape(InnerControlRadius)
    val TabOuterShape = RoundedCornerShape(TabOuterRadius)
    val TabPillShape = RoundedCornerShape(TabPillRadius)
    val ChipShape = RoundedCornerShape(InnerControlRadius)
    val ButtonShape = RoundedCornerShape(InnerControlRadius)
    val IconBadgeShape = RoundedCornerShape(InnerControlRadius)

    // Standard component heights & borders
    val MinTouchTarget = 48.dp
    val PrimaryCtaHeight = 48.dp
    val SlidingTabHeight = 48.dp
    val OptionChipVisualHeight = 40.dp
    val IconBadgeSize = 40.dp
    val IconSize = 20.dp
    val HairlineBorder = 1.dp
    val PreviewShadowElevation = 4.dp

    // Press scale feedback
    const val PressScale = 0.96f

    // Tabular numerals style for jitter-free slider metrics
    val TabularNumStyle = TextStyle(fontFeatureSettings = "tnum")

    // Motion physics (Open UI Motion Spec)
    fun slidingTabSpring() = spring<Dp>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun layoutResizeSpring() = spring<Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    fun pressScaleSpring() = spring<Float>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMedium,
    )

    fun isReducedMotion(context: Context): Boolean {
        val resolver = context.contentResolver
        val animatorScale = runCatching {
            AndroidSettings.Global.getFloat(resolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        val transitionScale = runCatching {
            AndroidSettings.Global.getFloat(resolver, AndroidSettings.Global.TRANSITION_ANIMATION_SCALE, 1f)
        }.getOrDefault(1f)
        return animatorScale == 0f || transitionScale == 0f
    }
}
