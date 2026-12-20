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
    primary = ElectricCyan,
    onPrimary = MidnightVoid,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = VividIndigoSoft,
    onSecondary = MidnightVoid,
    secondaryContainer = VividIndigoContainer,
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = Color(0xFF38BDF8),
    onTertiary = MidnightVoid,
    background = MidnightVoid,
    onBackground = SoftSnow,
    surface = MidnightSurface,
    onSurface = SoftSnow,
    surfaceVariant = MidnightSurfaceContainerHigh,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = MidnightVoid,
    surfaceContainerLow = MidnightSurfaceContainerLow,
    surfaceContainer = MidnightSurfaceContainer,
    surfaceContainerHigh = MidnightSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFF1A2646),
    outline = MidnightOutline,
    outlineVariant = MidnightOutlineVariant,
    error = StatusError,
    onError = Color.White
)

private val LiveConnectLightColorScheme = lightColorScheme(
    primary = DeepCyan,
    onPrimary = Color.White,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = Color(0xFF083344),
    secondary = DeepIndigo,
    onSecondary = Color.White,
    secondaryContainer = DeepIndigoContainer,
    onSecondaryContainer = Color(0xFF1E1B4B),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = CloudCanvas,
    onBackground = InkDark,
    surface = CloudSurface,
    onSurface = InkDark,
    surfaceVariant = CloudSurfaceContainerHigh,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = CloudSurface,
    surfaceContainerLow = CloudSurfaceContainerLow,
    surfaceContainer = CloudSurfaceContainer,
    surfaceContainerHigh = CloudSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFFD5DFEE),
    outline = CloudOutline,
    outlineVariant = CloudOutlineVariant,
    error = StatusError,
    onError = Color.White
)

val LiveConnectShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LiveConnectTheme(
    darkTheme: Boolean = true,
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
