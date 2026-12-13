package com.bud.ai.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.bud.ai.data.preferences.AccentOption
import com.bud.ai.data.preferences.ThemeMode

/** Semantic colours for one theme mode + accent. */
@Immutable
data class BudPalette(
    val isDark: Boolean,
    val background: Color,
    /** Colour of the soft illumination glow in the background. */
    val illumination: Color,
    val illuminationStrength: Float,
    /** Translucent panel colour, used over the cosmic background. */
    val surface: Color,
    val surfaceElevated: Color,
    val outline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    /** Accent tuned for use as text/icon colour on [background]. */
    val accentText: Color,
    val onAccent: Color,
    val starWhite: Color,
    val starBlue: Color,
    val dust: Color,
    val starBrightness: Float,
    val success: Color,
    val error: Color,
    val userBubble: Color,
    val budBubble: Color,
    /** Overlay drawn on custom wallpapers to keep text readable. */
    val wallpaperScrim: Color,
)

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return if (la > lb) la / lb else lb / la
}

private fun bestOn(color: Color): Color {
    val dark = Color(0xFF0B0F1A)
    return if (contrast(Color.White, color) >= contrast(dark, color)) Color.White else dark
}

fun budPalette(mode: ThemeMode, accentOption: AccentOption): BudPalette {
    val accent = Color(accentOption.argb)
    return when (mode) {
        ThemeMode.COSMIC_BLUE -> BudPalette(
            isDark = true,
            background = BudColors.OledBlack,
            illumination = lerp(BudColors.ElectricBlue, accent, 0.5f),
            illuminationStrength = 0.085f,
            surface = BudColors.CosmicSurface.copy(alpha = 0.84f),
            surfaceElevated = BudColors.CosmicSurfaceElevated,
            outline = accent.copy(alpha = 0.22f),
            textPrimary = BudColors.CosmicText,
            textSecondary = BudColors.CosmicTextSecondary,
            textMuted = BudColors.CosmicTextMuted,
            accent = accent,
            accentText = lerp(accent, Color.White, 0.25f),
            onAccent = bestOn(accent),
            starWhite = Color.White,
            starBlue = lerp(BudColors.StarBlue, accent, 0.3f),
            dust = lerp(BudColors.DustBlue, accent, 0.3f),
            starBrightness = 1f,
            success = BudColors.Success,
            error = BudColors.Error,
            userBubble = accent,
            budBubble = BudColors.CosmicSurface.copy(alpha = 0.86f),
            wallpaperScrim = Color.Black.copy(alpha = 0.5f),
        )
        ThemeMode.DARK -> BudPalette(
            isDark = true,
            background = BudColors.Charcoal,
            illumination = accent,
            illuminationStrength = 0.06f,
            surface = BudColors.CharcoalSurface.copy(alpha = 0.9f),
            surfaceElevated = BudColors.CharcoalSurfaceElevated,
            outline = Color.White.copy(alpha = 0.08f),
            textPrimary = BudColors.DarkText,
            textSecondary = BudColors.DarkTextSecondary,
            textMuted = BudColors.DarkTextMuted,
            accent = accent,
            accentText = lerp(accent, Color.White, 0.2f),
            onAccent = bestOn(accent),
            starWhite = Color.White.copy(alpha = 0.8f),
            starBlue = lerp(BudColors.StarBlue, accent, 0.3f),
            dust = Color(0xFF4A4E5A),
            starBrightness = 0.55f,
            success = BudColors.Success,
            error = BudColors.Error,
            userBubble = accent,
            budBubble = BudColors.CharcoalSurface.copy(alpha = 0.95f),
            wallpaperScrim = Color.Black.copy(alpha = 0.55f),
        )
        ThemeMode.LIGHT -> {
            val strong = lerp(accent, Color.Black, 0.22f)
            BudPalette(
                isDark = false,
                background = BudColors.LightBackground,
                illumination = accent,
                illuminationStrength = 0.10f,
                surface = BudColors.LightSurface.copy(alpha = 0.86f),
                surfaceElevated = BudColors.LightSurface,
                outline = BudColors.LightText.copy(alpha = 0.09f),
                textPrimary = BudColors.LightText,
                textSecondary = BudColors.LightTextSecondary,
                textMuted = BudColors.LightTextMuted,
                accent = strong,
                accentText = lerp(accent, Color.Black, 0.35f),
                onAccent = bestOn(strong),
                starWhite = lerp(accent, BudColors.LightText, 0.5f).copy(alpha = 0.5f),
                starBlue = accent.copy(alpha = 0.6f),
                dust = accent.copy(alpha = 0.5f),
                starBrightness = 0.5f,
                success = Color(0xFF0E9F6E),
                error = BudColors.ErrorOnLight,
                userBubble = strong,
                budBubble = BudColors.LightSurface.copy(alpha = 0.94f),
                wallpaperScrim = Color.White.copy(alpha = 0.45f),
            )
        }
    }
}

fun BudPalette.toColorScheme(): ColorScheme {
    val container = accent.copy(alpha = 0.22f).compositeOver(surfaceElevated)
    return if (isDark) {
        darkColorScheme(
            primary = accent, onPrimary = onAccent,
            primaryContainer = container, onPrimaryContainer = textPrimary,
            secondary = starBlue, onSecondary = Color.Black,
            background = background, onBackground = textPrimary,
            surface = surfaceElevated, onSurface = textPrimary,
            surfaceVariant = surfaceElevated, onSurfaceVariant = textSecondary,
            surfaceContainerLowest = background, surfaceContainerLow = surfaceElevated,
            surfaceContainer = surfaceElevated, surfaceContainerHigh = surfaceElevated,
            surfaceContainerHighest = surfaceElevated,
            outline = textMuted, outlineVariant = outline,
            error = error, onError = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = onAccent,
            primaryContainer = container, onPrimaryContainer = textPrimary,
            secondary = starBlue, onSecondary = Color.White,
            background = background, onBackground = textPrimary,
            surface = surfaceElevated, onSurface = textPrimary,
            surfaceVariant = Color(0xFFE8EDF7), onSurfaceVariant = textSecondary,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
            surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
            surfaceContainerHighest = Color(0xFFE8EDF7),
            outline = textMuted, outlineVariant = outline,
            error = error, onError = Color.White,
        )
    }
}
