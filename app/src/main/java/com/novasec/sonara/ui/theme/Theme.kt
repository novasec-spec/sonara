package com.novasec.sonara.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.novasec.sonara.data.Settings
import com.novasec.sonara.data.ThemeMode

data class Accent(val name: String, val color: Color)

val Accents = listOf(
    Accent("Violet", Color(0xFF8B6CFF)),
    Accent("Coral", Color(0xFFFF6B8A)),
    Accent("Mint", Color(0xFF2FD3A3)),
    Accent("Sky", Color(0xFF4EA8FF)),
    Accent("Amber", Color(0xFFFFB547)),
    Accent("Rose", Color(0xFFFF5CA8)),
    Accent("Lime", Color(0xFFA6E635)),
    Accent("Ice", Color(0xFF9EB7FF)),
)

data class SonaraLook(
    val dark: Boolean,
    val amoled: Boolean,
    val accent: Color,
    val reducedMotion: Boolean,
    val compact: Boolean,
    val artworkColors: Boolean,
    val blur: Boolean,
    /** Frosted glass bottom bar, cards and icon bubbles. */
    val glass: Boolean = true,
)

val LocalLook = staticCompositionLocalOf { SonaraLook(true, false, Accents[0].color, false, false, true, true) }

private fun onColor(c: Color) = if (c.luminance() > 0.45f) Color(0xFF111114) else Color.White

private fun darkScheme(accent: Color, amoled: Boolean): ColorScheme {
    val bg = if (amoled) Color.Black else Color(0xFF0E0E13)
    val surface = if (amoled) Color(0xFF060607) else Color(0xFF14141B)
    val container = if (amoled) Color(0xFF0E0E10) else Color(0xFF1B1B24)
    return darkColorScheme(
        primary = accent,
        onPrimary = onColor(accent),
        primaryContainer = lerp(container, accent, 0.28f),
        onPrimaryContainer = Color.White,
        secondary = lerp(accent, Color.White, 0.35f),
        onSecondary = Color(0xFF111114),
        secondaryContainer = lerp(container, accent, 0.18f),
        onSecondaryContainer = Color.White,
        tertiary = Color(0xFFFF8FA8),
        background = bg,
        onBackground = Color(0xFFF2F1F6),
        surface = surface,
        onSurface = Color(0xFFF2F1F6),
        surfaceVariant = container,
        onSurfaceVariant = Color(0xFFA9A8B6),
        surfaceContainerLowest = bg,
        surfaceContainerLow = surface,
        surfaceContainer = container,
        surfaceContainerHigh = if (amoled) Color(0xFF141417) else Color(0xFF22222D),
        surfaceContainerHighest = if (amoled) Color(0xFF1A1A1E) else Color(0xFF2A2A36),
        outline = Color(0xFF3A3A48),
        outlineVariant = Color(0xFF2A2A35),
        inverseSurface = Color(0xFFF2F1F6),
        inverseOnSurface = Color(0xFF14141B),
        error = Color(0xFFFF6B6B),
    )
}

private fun lightScheme(accent: Color): ColorScheme {
    val deep = lerp(accent, Color.Black, 0.18f)
    return lightColorScheme(
        primary = deep,
        onPrimary = onColor(deep),
        primaryContainer = lerp(Color.White, accent, 0.22f),
        onPrimaryContainer = Color(0xFF16121F),
        secondary = lerp(deep, Color.Black, 0.2f),
        secondaryContainer = lerp(Color.White, accent, 0.14f),
        onSecondaryContainer = Color(0xFF16121F),
        background = Color(0xFFF8F7FB),
        onBackground = Color(0xFF15141A),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF15141A),
        surfaceVariant = Color(0xFFEFEDF4),
        onSurfaceVariant = Color(0xFF5E5C6B),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF8F7FB),
        surfaceContainer = Color(0xFFF1EFF6),
        surfaceContainerHigh = Color(0xFFEAE8F1),
        surfaceContainerHighest = Color(0xFFE3E1EB),
        outline = Color(0xFFCAC7D4),
        outlineVariant = Color(0xFFE2E0EA),
        error = Color(0xFFD93A4A),
    )
}

private val base = Typography()
val SonaraTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge,
    bodyMedium = base.bodyMedium,
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

val Wordmark = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Black, letterSpacing = 6.sp, fontSize = 15.sp)

@Composable
fun SonaraTheme(settings: Settings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val amoled = settings.themeMode == ThemeMode.AMOLED
    val accent = Accents.getOrElse(settings.accent) { Accents[0] }.color
    val scheme = if (dark) darkScheme(accent, amoled) else lightScheme(accent)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val ctl = WindowCompat.getInsetsController(window, view)
            ctl.isAppearanceLightStatusBars = !dark
            ctl.isAppearanceLightNavigationBars = !dark
        }
    }
    val look = SonaraLook(dark, amoled, scheme.primary, settings.reducedMotion, settings.compactLists, settings.artworkColors, settings.blurBackground, settings.glassLook)
    CompositionLocalProvider(LocalLook provides look) {
        MaterialTheme(colorScheme = scheme, typography = SonaraTypography, content = content)
    }
}
