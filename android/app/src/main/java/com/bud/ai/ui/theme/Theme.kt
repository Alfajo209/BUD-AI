package com.bud.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.bud.ai.data.preferences.ThemePreferences

val LocalBudPalette = staticCompositionLocalOf { budPalette(ThemePreferences().themeMode, ThemePreferences().accent) }
val LocalThemePreferences = staticCompositionLocalOf { ThemePreferences() }

object BudTheme {
    val palette: BudPalette
        @Composable @ReadOnlyComposable get() = LocalBudPalette.current
    val prefs: ThemePreferences
        @Composable @ReadOnlyComposable get() = LocalThemePreferences.current
}

/**
 * Applies BUD's design system. Only BUD's own UI is themed; other apps are never touched.
 * Can be nested (Theme Studio's live preview renders a draft theme inside the real one).
 */
@Composable
fun BudTheme(prefs: ThemePreferences, content: @Composable () -> Unit) {
    val palette = remember(prefs.themeMode, prefs.accent) { budPalette(prefs.themeMode, prefs.accent) }
    val colorScheme = remember(palette) { palette.toColorScheme() }
    val density = LocalDensity.current
    // Based on the system font scale, so nested themes don't compound the user's text size choice.
    val systemFontScale = LocalConfiguration.current.fontScale
    val scaled = remember(density.density, systemFontScale, prefs.fontScale) {
        Density(density.density, systemFontScale * prefs.fontScale)
    }
    CompositionLocalProvider(
        LocalBudPalette provides palette,
        LocalThemePreferences provides prefs,
        LocalDensity provides scaled,
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = BudTypography, shapes = BudShapes, content = content)
    }
}
