package com.novasec.sonara.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novasec.sonara.ui.theme.LocalLook
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * SONARA's glass look: frosted panels with a thin light edge and a soft sheen on top.
 *
 * - [glassBackdrop] blurs whatever scrolls behind it (Android 12+; older phones get a soft tint).
 *   It is used for the floating bottom bar and the mini player.
 * - [glassCard] is a frosted fill for cards that sit in a list, where there is nothing to blur.
 * - [GlassIcon] puts an icon in a small glass bubble.
 *
 * Everything falls back to the old solid look when "Glass look" is off in Settings.
 */

/** The screen content behind the floating bars; set by the main shell when the glass look is on. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/** Height of the floating glass bars, so lists can scroll under them and still show their last row. */
val LocalBottomBarSpace = compositionLocalOf { 0.dp }

/** Bottom list padding that also clears the floating glass bars. */
@Composable
fun bottomSpace(extra: Dp = 24.dp): PaddingValues = PaddingValues(bottom = extra + LocalBottomBarSpace.current)

/** Top/bottom list padding that also clears the floating glass bars. */
@Composable
fun verticalSpace(top: Dp, bottom: Dp = top, horizontal: Dp = 0.dp): PaddingValues =
    PaddingValues(start = horizontal, end = horizontal, top = top, bottom = bottom + LocalBottomBarSpace.current)

/** True when the glass look is switched on. */
val glassOn: Boolean
    @Composable get() = LocalLook.current.glass

/** The light edge every glass shape has: bright at the top left, fading, then a faint rim at the bottom. */
@Composable
fun Modifier.glassEdge(shape: Shape, width: Dp = 1.dp): Modifier {
    val dark = LocalLook.current.dark
    val brush = if (dark) {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.42f),
            0.45f to Color.White.copy(alpha = 0.07f),
            1f to Color.White.copy(alpha = 0.20f),
            start = Offset.Zero, end = Offset.Infinite,
        )
    } else {
        Brush.linearGradient(
            0f to Color.White,
            0.5f to Color.White.copy(alpha = 0.55f),
            1f to Color.Black.copy(alpha = 0.08f),
            start = Offset.Zero, end = Offset.Infinite,
        )
    }
    return this.border(width, brush, shape)
}

/** The soft light that falls on the top half of a glass shape. */
@Composable
private fun sheen(): Brush {
    val dark = LocalLook.current.dark
    return Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.10f else 0.45f),
        0.5f to Color.White.copy(alpha = 0f),
    )
}

/**
 * Frosted glass that blurs what is behind it. Needs [LocalHazeState]; without it (or with the glass
 * look off) it falls back to a solid, slightly see-through panel so nothing breaks.
 */
@Composable
fun Modifier.glassBackdrop(shape: Shape, tint: Color = Color.Unspecified): Modifier {
    val scheme = MaterialTheme.colorScheme
    val look = LocalLook.current
    val haze = LocalHazeState.current
    val base = if (tint.isSpecified) tint else if (look.dark) scheme.surfaceContainerHigh else scheme.surface
    if (!look.glass || haze == null) return this.clip(shape).background(scheme.surfaceContainerHigh, shape)
    val style = HazeStyle(
        backgroundColor = scheme.background,
        tints = listOf(HazeTint(base.copy(alpha = if (look.dark) 0.55f else 0.62f))),
        blurRadius = 26.dp,
        noiseFactor = 0.06f,
        fallbackTint = HazeTint(base.copy(alpha = 0.94f)),
    )
    return this
        .clip(shape)
        .hazeEffect(state = haze, style = style)
        .background(sheen(), shape)
        .glassEdge(shape)
}

/** Frosted glass card for content that sits in a list. [accent] adds a light wash of colour. */
@Composable
fun Modifier.glassCard(shape: Shape, accent: Color = Color.Unspecified, accentAmount: Float = 0.16f): Modifier {
    val scheme = MaterialTheme.colorScheme
    val look = LocalLook.current
    if (!look.glass) return this.clip(shape).background(scheme.surfaceContainer, shape)
    val top = if (look.dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.78f)
    val bottom = if (look.dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.50f)
    val fill = if (accent.isSpecified) {
        Brush.linearGradient(listOf(lerp(top, accent, accentAmount * 1.6f).copy(alpha = top.alpha + accentAmount), bottom))
    } else {
        Brush.verticalGradient(listOf(top, bottom))
    }
    return this
        .clip(shape)
        .background(fill, shape)
        .background(sheen(), shape)
        .glassEdge(shape)
}

/**
 * An icon in a small glass bubble. With the glass look off it shows the plain icon, as before.
 * [selected] fills the bubble with a wash of the accent colour.
 */
@Composable
fun GlassIcon(
    icon: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    bubble: Dp = 38.dp,
    tint: Color = Color.Unspecified,
    selected: Boolean = false,
    shape: Shape = CircleShape,
) {
    val scheme = MaterialTheme.colorScheme
    val iconTint = if (tint.isSpecified) tint else if (selected) scheme.primary else scheme.onSurfaceVariant
    if (!glassOn) {
        Ic(icon, contentDescription, modifier = modifier, size = size, tint = iconTint)
        return
    }
    Box(
        modifier.size(bubble).glassCard(shape, accent = if (selected) scheme.primary else iconTint, accentAmount = if (selected) 0.30f else 0.12f),
        contentAlignment = Alignment.Center,
    ) { Ic(icon, contentDescription, size = size, tint = iconTint) }
}

/**
 * Soft blobs of the accent colour behind everything, so the frosted glass has some colour to catch.
 * Drawn only with the glass look on.
 */
@Composable
fun Modifier.glassAmbient(): Modifier {
    val look = LocalLook.current
    val scheme = MaterialTheme.colorScheme
    if (!look.glass) return this
    val a = if (look.amoled) 0.10f else if (look.dark) 0.16f else 0.14f
    return this
        .background(Brush.radialGradient(listOf(scheme.primary.copy(alpha = a), Color.Transparent), center = Offset(0f, 0f), radius = 1100f))
        .background(Brush.radialGradient(listOf(scheme.tertiary.copy(alpha = a * 0.7f), Color.Transparent), center = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY), radius = 1300f))
}


/**
 * For screens with buttons pinned to the bottom (editors, Wrapped): keeps the whole screen above the
 * floating glass bars instead of letting it run underneath. Does nothing with the glass look off.
 */
@Composable
fun AboveBars(content: @Composable () -> Unit) {
    val space = LocalBottomBarSpace.current
    Box(Modifier.fillMaxSize().padding(bottom = space)) {
        CompositionLocalProvider(LocalBottomBarSpace provides 0.dp) { content() }
    }
}
