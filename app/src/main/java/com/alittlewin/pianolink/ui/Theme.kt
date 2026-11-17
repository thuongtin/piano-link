package com.alittlewin.pianolink.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Dark = darkColorScheme(
    primary = Color(0xFFA8DDA0), onPrimary = Color(0xFF0E3815),
    primaryContainer = Color(0xFF24502A), onPrimaryContainer = Color(0xFFC4F2BA),
    secondary = Color(0xFFBCCBB6), onSecondary = Color(0xFF263424),
    secondaryContainer = Color(0xFF3C4B39), onSecondaryContainer = Color(0xFFD8E7D1),
    tertiary = Color(0xFFF1C46A), onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF5B4300), onTertiaryContainer = Color(0xFFFFDFA0),
    background = Color(0xFF0F1511), onBackground = Color(0xFFE0E6DC),
    surface = Color(0xFF0F1511), onSurface = Color(0xFFE0E6DC),
    surfaceVariant = Color(0xFF414940), onSurfaceVariant = Color(0xFFC1C9BD),
    surfaceContainerLowest = Color(0xFF0A0F0B), surfaceContainerLow = Color(0xFF171E19),
    surfaceContainer = Color(0xFF1B231D), surfaceContainerHigh = Color(0xFF252D27),
    surfaceContainerHighest = Color(0xFF303832),
    outline = Color(0xFF8B9388), outlineVariant = Color(0xFF414940),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)

private val Light = lightColorScheme(
    primary = Color(0xFF2F6A33), onPrimary = Color.White,
    primaryContainer = Color(0xFFB1F1A9), onPrimaryContainer = Color(0xFF002106),
    secondary = Color(0xFF526350), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E8CF), onSecondaryContainer = Color(0xFF101F10),
    tertiary = Color(0xFF7A5900), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDFA0), onTertiaryContainer = Color(0xFF261A00),
    background = Color(0xFFF7FBF2), onBackground = Color(0xFF181D17),
    surface = Color(0xFFF7FBF2), onSurface = Color(0xFF181D17),
    surfaceVariant = Color(0xFFDEE5D8), onSurfaceVariant = Color(0xFF424940),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F5EC),
    surfaceContainer = Color(0xFFEBEFE6), surfaceContainerHigh = Color(0xFFE6E9E1),
    surfaceContainerHighest = Color(0xFFE0E4DB),
    outline = Color(0xFF72796F), outlineVariant = Color(0xFFC2C8BD),
)

@Immutable
data class HandColors(val right: Color, val left: Color, val both: Color)

val LocalHandColors = staticCompositionLocalOf { HandColors(Color(0xFF4F8DF7), Color(0xFFF08A4B), Color(0xFFB57EDC)) }

@Composable
fun PianoLinkTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val base = Typography()
    val typography = base.copy(
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
    )
    val hands = if (dark) HandColors(Color(0xFF5B9BFF), Color(0xFFFF9452), Color(0xFFC08BEA))
    else HandColors(Color(0xFF1D5FD1), Color(0xFFC2410C), Color(0xFF7E3FB5))
    androidx.compose.runtime.CompositionLocalProvider(LocalHandColors provides hands) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = typography, content = content)
    }
}
