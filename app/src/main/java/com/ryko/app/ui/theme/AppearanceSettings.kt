package com.ryko.app.ui.theme

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color

data class AppearanceSettings(
    val themeMode: String = THEME_SYSTEM,
    val palette: String = PALETTE_RYKO,
    val colorStyle: String = STYLE_EXPRESSIVE,
    val useWallpaperColors: Boolean = false,
    val amoledDark: Boolean = false,
) {
    fun save(preferences: SharedPreferences) {
        preferences.edit()
            .putString(KEY_THEME_MODE, themeMode)
            .putString(KEY_PALETTE, palette)
            .putString(KEY_COLOR_STYLE, colorStyle)
            .putBoolean(KEY_WALLPAPER_COLORS, useWallpaperColors)
            .putBoolean(KEY_AMOLED, amoledDark)
            .apply()
    }

    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        const val PALETTE_RYKO = "Ryko Teal"
        const val PALETTE_OCEAN = "Ocean"
        const val PALETTE_VIOLET = "Violet"
        const val PALETTE_EMERALD = "Emerald"
        const val PALETTE_ROSE = "Rose"
        const val PALETTE_AMBER = "Amber"

        const val STYLE_EXPRESSIVE = "expressive"
        const val STYLE_VIBRANT = "vibrant"
        const val STYLE_TONAL_SPOT = "tonal_spot"

        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_PALETTE = "palette"
        private const val KEY_COLOR_STYLE = "color_style"
        private const val KEY_WALLPAPER_COLORS = "wallpaper_colors"
        private const val KEY_AMOLED = "amoled_dark"

        fun load(preferences: SharedPreferences) = AppearanceSettings(
            themeMode = preferences.getString(KEY_THEME_MODE, THEME_SYSTEM) ?: THEME_SYSTEM,
            palette = preferences.getString(KEY_PALETTE, PALETTE_RYKO) ?: PALETTE_RYKO,
            colorStyle = preferences.getString(KEY_COLOR_STYLE, STYLE_EXPRESSIVE) ?: STYLE_EXPRESSIVE,
            useWallpaperColors = preferences.getBoolean(KEY_WALLPAPER_COLORS, false),
            amoledDark = preferences.getBoolean(KEY_AMOLED, false),
        )

        fun seedColor(palette: String): Color = when (palette) {
            PALETTE_OCEAN -> Color(0xFF3688D8)
            PALETTE_VIOLET -> Color(0xFF8755C7)
            PALETTE_EMERALD -> Color(0xFF16866A)
            PALETTE_ROSE -> Color(0xFFD6537C)
            PALETTE_AMBER -> Color(0xFFB97818)
            else -> Color(0xFF008F83)
        }
    }
}
