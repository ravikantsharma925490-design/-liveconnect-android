package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LiveConnectDarkColorScheme = darkColorScheme(
    primary = BrandBlueHover,
    onPrimary = Color.White,
    primaryContainer = BrandBlueContainerDark,
    onPrimaryContainer = Color(0xFFBFDBFE),
    secondary = BrandBlueLight,
    onSecondary = NeutralDarkCanvas,
    secondaryContainer = BrandBlueSoftDark,
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = StatusSuccess,
    onTertiary = Color.White,
    background = NeutralDarkCanvas,
    onBackground = NeutralDarkText,
    surface = NeutralDarkSurface,
    onSurface = NeutralDarkText,
    surfaceVariant = NeutralDarkContainerHigh,
    onSurfaceVariant = NeutralDarkTextMuted,
    surfaceContainerLowest = NeutralDarkCanvas,
    surfaceContainerLow = NeutralDarkContainerLow,
    surfaceContainer = NeutralDarkContainer,
    surfaceContainerHigh = NeutralDarkContainerHigh,
    surfaceContainerHighest = Color(0xFF303030),
    outline = NeutralDarkOutline,
    outlineVariant = NeutralDarkOutlineVariant,
    error = StatusError,
    onError = Color.White
)

private val LiveConnectLightColorScheme = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueContainerLight,
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = StatusIndigo,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEF2FF),
    onSecondaryContainer = Color(0xFF312E81),
    tertiary = StatusSuccess,
    onTertiary = Color.White,
    background = NeutralLightCanvas,
    onBackground = NeutralLightText,
    surface = NeutralLightSurface,
    onSurface = NeutralLightText,
    surfaceVariant = NeutralLightContainerHigh,
    onSurfaceVariant = NeutralLightTextMuted,
    surfaceContainerLowest = NeutralLightSurface,
    surfaceContainerLow = NeutralLightContainerLow,
    surfaceContainer = NeutralLightContainer,
    surfaceContainerHigh = NeutralLightContainerHigh,
    surfaceContainerHighest = Color(0xFFD4D4D4),
    outline = NeutralLightOutline,
    outlineVariant = NeutralLightOutlineVariant,
    error = StatusError,
    onError = Color.White
)

val LiveConnectShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LiveConnectTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) LiveConnectDarkColorScheme else LiveConnectLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = LiveConnectTypography,
        shapes = LiveConnectShapes,
        content = content
    )
}
