package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode

@Immutable
data class SemanticColors(
    val smooth: Color,
    val smoothContainer: Color,
    val moderate: Color,
    val moderateContainer: Color,
    val tight: Color,
    val tightContainer: Color,
    val cached: Color,
    val buffers: Color,
    val border: Color,
    val textTertiary: Color
)

private val LightSemanticColors = SemanticColors(
    smooth = MintSmooth,
    smoothContainer = MintContainer,
    moderate = AmberModerate,
    moderateContainer = AmberContainer,
    tight = CoralTight,
    tightContainer = CoralContainer,
    cached = IndigoCached,
    buffers = CyanBuffers,
    border = PorcelainBorder,
    textTertiary = InkTertiary
)

private val DarkSemanticColors = SemanticColors(
    smooth = MintSmoothDark,
    smoothContainer = MintContainerDark,
    moderate = AmberModerateDark,
    moderateContainer = AmberContainerDark,
    tight = CoralTightDark,
    tightContainer = CoralContainerDark,
    cached = IndigoCachedDark,
    buffers = CyanBuffersDark,
    border = ObsidianBorder,
    textTertiary = MistTertiary
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColors = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = CobaltOnContainer,
    secondary = MintSmooth,
    onSecondary = Color.White,
    secondaryContainer = MintContainer,
    onSecondaryContainer = InkPrimary,
    tertiary = IndigoCached,
    onTertiary = Color.White,
    background = PorcelainBackground,
    onBackground = InkPrimary,
    surface = PorcelainSurface,
    onSurface = InkPrimary,
    surfaceVariant = PorcelainSurfaceSubtle,
    onSurfaceVariant = InkSecondary,
    outline = PorcelainBorder,
    outlineVariant = PorcelainBorder,
    error = CoralTight,
    errorContainer = CoralContainer,
    onErrorContainer = CoralTight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = PorcelainSurface,
    surfaceContainerHigh = Color(0xFFECEFF4),
    surfaceContainerHighest = PorcelainSurfaceSubtle
)

private val DarkColors = darkColorScheme(
    primary = SkyPrimary,
    onPrimary = Color(0xFF001C3A),
    primaryContainer = SkyContainer,
    onPrimaryContainer = SkyOnContainer,
    secondary = MintSmoothDark,
    onSecondary = Color(0xFF002117),
    secondaryContainer = MintContainerDark,
    onSecondaryContainer = MistPrimary,
    tertiary = IndigoCachedDark,
    onTertiary = Color.White,
    background = ObsidianBackground,
    onBackground = MistPrimary,
    surface = ObsidianSurface,
    onSurface = MistPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = MistSecondary,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder,
    error = CoralTightDark,
    errorContainer = CoralContainerDark,
    onErrorContainer = CoralTightDark,
    surfaceContainerLowest = Color(0xFF0D1016),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceElevated,
    surfaceContainerHighest = Color(0xFF252A36)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SmoothRamTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (useDark) DarkColors else LightColors
    val semanticColors = if (useDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

object SmoothRamThemeTokens {
    val semantic: SemanticColors
        @Composable get() = LocalSemanticColors.current
}
