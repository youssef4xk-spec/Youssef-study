package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Deep Abyss Ocean Backdrop
val AbyssNight = Color(0xFF050916)
val AbyssMid = Color(0xFF0A142D)
val AbyssDeep = Color(0xFF0F1E42)

// Liquid Glass Surfaces & Specular Highlights
val GlassFillBase = Color(0x14FFFFFF)
val GlassFillElevated = Color(0x21FFFFFF)
val GlassFillBright = Color(0x2FFFFFFF)
val GlassRimTop = Color(0x6BFFFFFF)
val GlassRimMid = Color(0x1CFFFFFF)
val GlassRimBottom = Color(0x475CE1E6)

// Iridescent Accents
val GlacierCyan = Color(0xFF5CE1E6)
val SkyPrism = Color(0xFF60A5FA)
val PeriwinkleIris = Color(0xFF9D8CFF)
val AuroraMint = Color(0xFF34D399)
val AmberPearl = Color(0xFFFBBF24)
val CoralRose = Color(0xFFFB7185)
val PrismIndigo = Color(0xFF6366F1)

// Text Hierarchy
val IceWhite = Color(0xFFF4F8FF)
val MistSecondary = Color(0xFFAEC0DE)
val SlateMuted = Color(0xFF7286AA)

// Error
val ErrorGlass = Color(0xFFFB7185)
val ErrorGlassBg = Color(0x26FB7185)

fun accentColorForKey(key: String): Color = when (key.lowercase()) {
    "cyan" -> GlacierCyan
    "indigo" -> SkyPrism
    "mint" -> AuroraMint
    "iris" -> PeriwinkleIris
    "amber" -> AmberPearl
    "rose" -> CoralRose
    else -> GlacierCyan
}
