package com.bud.ai.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

class ThemeRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val wallpaper = stringPreferencesKey("wallpaper")
        val customWallpaper = stringPreferencesKey("custom_wallpaper_path")
        val accent = stringPreferencesKey("accent")
        val fontScale = floatPreferencesKey("font_scale")
        val orbStyle = stringPreferencesKey("orb_style")
        val animations = booleanPreferencesKey("animations_enabled")
        val starIntensity = floatPreferencesKey("star_intensity")
        val all = listOf(themeMode, wallpaper, customWallpaper, accent, fontScale, orbStyle, animations, starIntensity)
    }

    val preferences: Flow<ThemePreferences> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toThemePreferences() }
        .distinctUntilChanged()

    suspend fun save(prefs: ThemePreferences) {
        dataStore.edit { p ->
            p[Keys.themeMode] = prefs.themeMode.name
            p[Keys.wallpaper] = prefs.wallpaper.name
            val path = prefs.customWallpaperPath
            if (path == null) p.remove(Keys.customWallpaper) else p[Keys.customWallpaper] = path
            p[Keys.accent] = prefs.accent.name
            p[Keys.fontScale] = prefs.fontScale
            p[Keys.orbStyle] = prefs.orbStyle.name
            p[Keys.animations] = prefs.animationsEnabled
            p[Keys.starIntensity] = prefs.starIntensity
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.themeMode] = mode.name }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.animations] = enabled }
    }

    suspend fun restoreDefaults() {
        dataStore.edit { p -> Keys.all.forEach { p.remove(it) } }
    }

    private fun Preferences.toThemePreferences(): ThemePreferences {
        val d = ThemePreferences()
        val wallpaper = enumOrDefault(this[Keys.wallpaper], d.wallpaper)
        val customPath = this[Keys.customWallpaper]
        return ThemePreferences(
            themeMode = enumOrDefault(this[Keys.themeMode], d.themeMode),
            // A custom wallpaper without a stored image falls back to the default.
            wallpaper = if (wallpaper == WallpaperOption.CUSTOM && customPath == null) d.wallpaper else wallpaper,
            customWallpaperPath = customPath,
            accent = enumOrDefault(this[Keys.accent], d.accent),
            fontScale = (this[Keys.fontScale] ?: d.fontScale)
                .coerceIn(ThemePreferences.MIN_FONT_SCALE, ThemePreferences.MAX_FONT_SCALE),
            orbStyle = enumOrDefault(this[Keys.orbStyle], d.orbStyle),
            animationsEnabled = this[Keys.animations] ?: d.animationsEnabled,
            starIntensity = (this[Keys.starIntensity] ?: d.starIntensity).coerceIn(0f, 1f),
        )
    }
}

internal inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
    name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
