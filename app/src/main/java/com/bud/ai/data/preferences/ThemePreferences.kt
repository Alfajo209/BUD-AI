package com.bud.ai.data.preferences

/** Overall colour scheme of BUD. Cosmic Blue is the default. */
enum class ThemeMode(val label: String, val description: String) {
    COSMIC_BLUE("Cosmic Blue", "OLED black with electric-blue starlight"),
    DARK("Dark", "Calm charcoal, minimal glow"),
    LIGHT("Light", "Bright and clean for daylight"),
}

/** Background behind every BUD screen. */
enum class WallpaperOption(val label: String) {
    COSMIC_STARS("Cosmic stars"),
    NEBULA_DRIFT("Nebula drift"),
    SOLID("Solid"),
    CUSTOM("Custom image"),
}

enum class AccentOption(val label: String, val argb: Long) {
    ELECTRIC_BLUE("Electric blue", 0xFF2F7BFF),
    CYAN("Cyan", 0xFF22D3EE),
    VIOLET("Violet", 0xFF8B5CF6),
    EMERALD("Emerald", 0xFF10B981),
    AMBER("Amber", 0xFFF59E0B),
    ROSE("Rose", 0xFFF43F5E),
}

enum class OrbStyle(val label: String, val description: String) {
    NEBULA("Nebula", "Flowing light inside a glowing sphere"),
    HALO("Halo", "A luminous ring around a dark core"),
    MINIMAL("Minimal", "A calm, flat sphere"),
}

/** Every Theme Studio choice. Persisted by [ThemeRepository]. */
data class ThemePreferences(
    val themeMode: ThemeMode = ThemeMode.COSMIC_BLUE,
    val wallpaper: WallpaperOption = WallpaperOption.COSMIC_STARS,
    val customWallpaperPath: String? = null,
    val accent: AccentOption = AccentOption.ELECTRIC_BLUE,
    val fontScale: Float = 1f,
    val orbStyle: OrbStyle = OrbStyle.NEBULA,
    val animationsEnabled: Boolean = true,
    val starIntensity: Float = 0.7f,
) {
    companion object {
        const val MIN_FONT_SCALE = 0.85f
        const val MAX_FONT_SCALE = 1.3f
    }
}
