package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Pure AMOLED Obsidian palette & translucent glass tokens
val ObsidianVoid = Color(0xFF05070B)
val ObsidianSurface = Color(0xFF0C1018)
val GlassCardFill = Color(0xD910151F)
val GlassCardElevated = Color(0xEB151C2A)
val GlassBorderBright = Color(0x2BFFFFFF)
val GlassBorderSubtle = Color(0x0DFFFFFF)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

// Thermal-Reactive Accent Spectrum
val CoolCyan = Color(0xFF00E5FF)
val BalancedEmerald = Color(0xFF00E676)
val WarmAmber = Color(0xFFFFB300)
val ThermalCrimson = Color(0xFFFF2A5F)

// Chart Secondary Series Accents
val WattageGold = Color(0xFFFFC857)
val SignalViolet = Color(0xFF9D7BFF)

fun thermalAccentForTemp(tempC: Float): Color = when {
    tempC >= 41.0f -> ThermalCrimson
    tempC >= 38.0f -> WarmAmber
    tempC >= 36.0f -> BalancedEmerald
    else -> CoolCyan
}
