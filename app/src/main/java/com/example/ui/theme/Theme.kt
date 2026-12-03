package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val JarvisColorScheme = darkColorScheme(
    primary = ArcCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = SlateElevated,
    onPrimaryContainer = ArcCyan,
    secondary = PlasmaBlue,
    onSecondary = CoolWhite,
    secondaryContainer = SlateGlass,
    onSecondaryContainer = CoolWhite,
    tertiary = AmberTelemetry,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = CoolWhite,
    surface = SlateGlass,
    onSurface = CoolWhite,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = MutedSteel,
    outline = SlateOutline,
    error = AlertRed,
    onError = Color.White
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun JarvisTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
