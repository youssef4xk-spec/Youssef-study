package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LiquidGlassColorScheme = darkColorScheme(
    primary = GlacierCyan,
    onPrimary = AbyssNight,
    primaryContainer = AbyssDeep,
    onPrimaryContainer = IceWhite,
    secondary = PeriwinkleIris,
    onSecondary = AbyssNight,
    secondaryContainer = GlassFillElevated,
    onSecondaryContainer = IceWhite,
    tertiary = AuroraMint,
    onTertiary = AbyssNight,
    background = AbyssNight,
    onBackground = IceWhite,
    surface = AbyssMid,
    onSurface = IceWhite,
    surfaceVariant = GlassFillBase,
    onSurfaceVariant = MistSecondary,
    outline = GlassRimMid,
    outlineVariant = GlassFillElevated,
    error = ErrorGlass,
    onError = AbyssNight,
    errorContainer = ErrorGlassBg,
    onErrorContainer = IceWhite
)

private val LiquidGlassShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun YoussefStudyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LiquidGlassColorScheme,
        typography = AppTypography,
        shapes = LiquidGlassShapes,
        content = content
    )
}
