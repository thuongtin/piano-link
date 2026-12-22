package com.alittlewin.pianolink.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alittlewin.pianolink.library.ThemeMode

// Ivory and ebony: neutral warm greys, so the score and the hand colours carry the colour. See docs/DESIGN-UI-V3.md.
private val Dark = darkColorScheme(
    primary = Color(0xFF86D6BE), onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF1E4A3E), onPrimaryContainer = Color(0xFFBFEEDF),
    inversePrimary = Color(0xFF0E6552),
    secondary = Color(0xFFCDC7B8), onSecondary = Color(0xFF33302A),
    secondaryContainer = Color(0xFF3A3832), onSecondaryContainer = Color(0xFFE9E4D6),
    tertiary = Color(0xFFEBC06D), onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF56400F), onTertiaryContainer = Color(0xFFFFE3AE),
    background = Color(0xFF121211), onBackground = Color(0xFFEDEAE2),
    surface = Color(0xFF121211), onSurface = Color(0xFFEDEAE2),
    surfaceVariant = Color(0xFF2E2D2A), onSurfaceVariant = Color(0xFFB9B4A8),
    surfaceTint = Color(0xFF121211),
    surfaceBright = Color(0xFF393833), surfaceDim = Color(0xFF121211),
    surfaceContainerLowest = Color(0xFF0C0C0B), surfaceContainerLow = Color(0xFF1B1B19),
    surfaceContainer = Color(0xFF1B1B19), surfaceContainerHigh = Color(0xFF232320),
    surfaceContainerHighest = Color(0xFF2E2D2A),
    inverseSurface = Color(0xFFEDEAE2), inverseOnSurface = Color(0xFF1C1B18),
    outline = Color(0xFF928D80), outlineVariant = Color(0xFF3F3D37),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF5C1F1B), onErrorContainer = Color(0xFFF9DEDC),
)

private val Light = lightColorScheme(
    primary = Color(0xFF0E6552), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE9DF), onPrimaryContainer = Color(0xFF06382D),
    inversePrimary = Color(0xFF86D6BE),
    secondary = Color(0xFF5F5B50), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4DDCB), onSecondaryContainer = Color(0xFF2A2720),
    tertiary = Color(0xFF835400), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFBE3B5), onTertiaryContainer = Color(0xFF3A2600),
    background = Color(0xFFFAF7F0), onBackground = Color(0xFF1C1B18),
    surface = Color(0xFFFAF7F0), onSurface = Color(0xFF1C1B18),
    surfaceVariant = Color(0xFFE4DED1), onSurfaceVariant = Color(0xFF57534A),
    surfaceTint = Color(0xFFFAF7F0),
    surfaceBright = Color(0xFFFFFDF8), surfaceDim = Color(0xFFDDD7C9),
    surfaceContainerLowest = Color(0xFFFFFDF8), surfaceContainerLow = Color(0xFFF3EFE6),
    surfaceContainer = Color(0xFFF3EFE6), surfaceContainerHigh = Color(0xFFECE7DC),
    surfaceContainerHighest = Color(0xFFE4DED1),
    inverseSurface = Color(0xFF32302B), inverseOnSurface = Color(0xFFF5F1E8),
    outline = Color(0xFF7D776A), outlineVariant = Color(0xFFD6CFC0),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
)

@Immutable
data class HandColors(val right: Color, val left: Color, val both: Color)

val LocalHandColors = staticCompositionLocalOf { HandColors(Color(0xFF4F8DF7), Color(0xFFF08A4B), Color(0xFFB57EDC)) }

/** Serif for names of screens and pieces, like a printed score; sans for everything one operates. Nothing below 12 sp. */
private val AppTypography = Typography().let { base ->
    fun serif(size: Int, line: Int) =
        TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp)
    fun sans(size: Int, line: Int, weight: FontWeight) =
        TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)
    base.copy(
        headlineLarge = serif(32, 40), headlineMedium = serif(28, 36), headlineSmall = serif(24, 31),
        titleLarge = serif(22, 29),
        titleMedium = sans(18, 24, FontWeight.SemiBold), titleSmall = sans(17, 23, FontWeight.Medium),
        bodyLarge = sans(16, 23, FontWeight.Normal), bodyMedium = sans(14, 20, FontWeight.Normal),
        bodySmall = sans(13, 18, FontWeight.Normal),
        labelLarge = sans(14, 20, FontWeight.Medium), labelMedium = sans(13, 18, FontWeight.Medium),
        labelSmall = sans(12, 16, FontWeight.Medium),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PianoLinkTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val hands = if (dark) HandColors(Color(0xFF5B9BFF), Color(0xFFFF9452), Color(0xFFC08BEA))
    else HandColors(Color(0xFF1D5FD1), Color(0xFFC2410C), Color(0xFF7E3FB5))
    CompositionLocalProvider(LocalHandColors provides hands) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
