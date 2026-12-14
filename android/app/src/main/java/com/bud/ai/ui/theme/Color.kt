package com.bud.ai.ui.theme

import androidx.compose.ui.graphics.Color

/** Raw colour tokens. Screens should use [BudPalette] via BudTheme.palette, not these directly. */
object BudColors {
    val OledBlack = Color(0xFF000000)
    val ElectricBlue = Color(0xFF2F7BFF)
    val StarBlue = Color(0xFF6FB1FF)
    val DustBlue = Color(0xFF3B5BA8)
    val NebulaViolet = Color(0xFF6D4AFF)

    val CosmicSurface = Color(0xFF0A0F1E)
    val CosmicSurfaceElevated = Color(0xFF111833)
    val CosmicText = Color(0xFFF4F7FF)
    val CosmicTextSecondary = Color(0xFFB4BFD8)
    val CosmicTextMuted = Color(0xFF8390AD)

    val Charcoal = Color(0xFF0F1014)
    val CharcoalSurface = Color(0xFF1A1C22)
    val CharcoalSurfaceElevated = Color(0xFF23262E)
    val DarkText = Color(0xFFF1F2F5)
    val DarkTextSecondary = Color(0xFFB9BCC6)
    val DarkTextMuted = Color(0xFF878B97)

    val LightBackground = Color(0xFFF3F6FC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightText = Color(0xFF0D1324)
    val LightTextSecondary = Color(0xFF3F4A63)
    val LightTextMuted = Color(0xFF5F6A82)

    val Success = Color(0xFF34D399)
    val Error = Color(0xFFF26D6D)
    val ErrorOnLight = Color(0xFFC62E3A)
    /** Waiting for the user (confirmation cards, orb halo). */
    val Attention = Color(0xFFFFB547)

    /** BUD logo gradient: red, yellow, green, blue. */
    val LogoRed = Color(0xFFFF4D5E)
    val LogoYellow = Color(0xFFFFC83D)
    val LogoGreen = Color(0xFF2EDB8A)
    val LogoBlue = Color(0xFF3D7BFF)
}
