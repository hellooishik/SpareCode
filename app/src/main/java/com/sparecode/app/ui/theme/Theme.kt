package com.sparecode.app.ui.theme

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

private val LightColors = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = VioletSoft,
    onPrimaryContainer = VioletDeep,
    secondary = Tangerine,
    onSecondary = Color.White,
    secondaryContainer = TangerineSoft,
    onSecondaryContainer = TangerineDark,
    tertiary = Mint,
    tertiaryContainer = MintSoft,
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Paper,
    onSurfaceVariant = InkMuted,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainerHigh = VioletSoft,
    outline = Outline,
    outlineVariant = Outline,
    error = Danger,
)

private val DarkColors = darkColorScheme(
    primary = VioletLight,
    onPrimary = VioletNight,
    primaryContainer = VioletNight,
    onPrimaryContainer = VioletSoft,
    secondary = Tangerine,
    onSecondary = Color.White,
    secondaryContainer = TangerineDark,
    onSecondaryContainer = TangerineSoft,
    tertiary = Mint,
    tertiaryContainer = Color(0xFF0B3D30),
    background = NightBg,
    onBackground = NightText,
    surface = NightSurface,
    onSurface = NightText,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = NightMuted,
    surfaceContainer = NightSurface,
    surfaceContainerLow = NightSurface,
    surfaceContainerHigh = NightSurfaceHigh,
    outline = NightOutline,
    outlineVariant = NightOutline,
    error = Danger,
)

/** Colours outside the Material scheme: the hero gradient and status tints. */
@Immutable
data class ExtraColors(val heroStart: Color, val heroEnd: Color, val success: Color, val successSoft: Color)

val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors(Violet, VioletDeep, Mint, MintSoft)
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun SpareCodeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val extra = if (darkTheme) {
        ExtraColors(Color(0xFF3B2A9E), Color(0xFF1C1450), Mint, Color(0xFF0B3D30))
    } else {
        ExtraColors(Violet, VioletDeep, Mint, MintSoft)
    }
    CompositionLocalProvider(LocalExtraColors provides extra) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = Typography,
            shapes = AppShapes,
            content = content,
        )
    }
}
