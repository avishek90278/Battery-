package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalThermalAccent = staticCompositionLocalOf { CoolCyan }

@Composable
fun ThermoPulseTheme(
    thermalAccent: Color = CoolCyan,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = thermalAccent,
        onPrimary = ObsidianVoid,
        primaryContainer = GlassCardElevated,
        onPrimaryContainer = TextPrimary,
        secondary = SignalViolet,
        onSecondary = ObsidianVoid,
        tertiary = WattageGold,
        onTertiary = ObsidianVoid,
        background = ObsidianVoid,
        onBackground = TextPrimary,
        surface = ObsidianSurface,
        onSurface = TextPrimary,
        surfaceVariant = GlassCardFill,
        onSurfaceVariant = TextSecondary,
        outline = GlassBorderBright,
        outlineVariant = GlassBorderSubtle,
        error = ThermalCrimson,
        onError = ObsidianVoid
    )

    CompositionLocalProvider(LocalThermalAccent provides thermalAccent) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
