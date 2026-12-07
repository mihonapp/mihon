package com.ryko.app.ui.theme

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color

data class AppearanceSettings(
    val themeMode: String = THEME_SYSTEM,
    val palette: String = PALETTE_RYKO,
    val colorStyle: String = STYLE_EXPRESSIVE,
    val customColorHex: String = "#008F83",
    val useWallpaperColors: Boolean = false,
    val amoledDark: Boolean = false,
    val displaySize: String = DISPLAY_DEFAULT,
    val fontPath: String = "",
    val fontName: String = FONT_SYSTEM,
    val animationMode: String = ANIMATION_FULL,
    val cardShape: String = SHAPE_DEFAULT,
    val spacing: String = SPACING_COMFORTABLE,
    val backgroundHex: String = "",
    val cardHex: String = "",
    val navigationStyle: String = NAV_DEFAULT,
) {
    fun save(preferences: SharedPreferences) {
        preferences.edit()
            .putString(KEY_THEME_MODE, themeMode)
            .putString(KEY_PALETTE, palette)
            .putString(KEY_COLOR_STYLE, colorStyle)
            .putString(KEY_CUSTOM_COLOR, customColorHex)
            .putBoolean(KEY_WALLPAPER_COLORS, useWallpaperColors)
            .putBoolean(KEY_AMOLED, amoledDark)
            .putString(KEY_DISPLAY_SIZE, displaySize)
            .putString(KEY_FONT_PATH, fontPath)
            .putString(KEY_FONT_NAME, fontName)
            .putString(KEY_ANIMATION_MODE, animationMode)
            .putString(KEY_CARD_SHAPE, cardShape)
            .putString(KEY_SPACING, spacing)
            .putString(KEY_BACKGROUND, backgroundHex)
            .putString(KEY_CARD, cardHex)
            .putString(KEY_NAVIGATION, navigationStyle)
            .apply()
    }

    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        const val PALETTE_DYNAMIC = "Dynamic"
        const val PALETTE_RYKO = "Ryko Teal"
        const val PALETTE_PINK = "Pink"
        const val PALETTE_BLUE = "Blue"
        const val PALETTE_GREEN = "Green"
        const val PALETTE_PURPLE = "Purple"
        const val PALETTE_ORANGE = "Orange"
        const val PALETTE_TEAL = "Teal"
        const val PALETTE_RED = "Red"
        const val PALETTE_INDIGO = "Indigo"
        const val PALETTE_AMBER = "Amber"
        const val PALETTE_CYAN = "Cyan"
        const val PALETTE_CUSTOM = "Custom"

        const val STYLE_TONAL_SPOT = "tonal_spot"
        const val STYLE_NEUTRAL = "neutral"
        const val STYLE_VIBRANT = "vibrant"
        const val STYLE_EXPRESSIVE = "expressive"
        const val STYLE_RAINBOW = "rainbow"
        const val STYLE_FRUIT_SALAD = "fruit_salad"
        const val STYLE_MONOCHROME = "monochrome"
        const val STYLE_FIDELITY = "fidelity"
        const val STYLE_CONTENT = "content"
        const val STYLE_CMF = "cmf"

        const val DISPLAY_SMALL = "small"
        const val DISPLAY_DEFAULT = "default"
        const val DISPLAY_LARGE = "large"
        const val DISPLAY_LARGER = "larger"

        const val FONT_SYSTEM = "System Default"

        const val ANIMATION_FULL = "full"
        const val ANIMATION_REDUCED = "reduced"
        const val ANIMATION_OFF = "off"

        const val SHAPE_DEFAULT = "default"
        const val SHAPE_ROUNDED = "rounded"
        const val SHAPE_EXTRA_ROUNDED = "extra_rounded"

        const val SPACING_COMPACT = "compact"
        const val SPACING_COMFORTABLE = "comfortable"
        const val NAV_DEFAULT = "default"
        const val NAV_PILL = "pill"
        const val NAV_MINIMAL = "minimal"

        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_PALETTE = "palette"
        private const val KEY_COLOR_STYLE = "color_style"
        private const val KEY_CUSTOM_COLOR = "custom_color_hex"
        private const val KEY_WALLPAPER_COLORS = "wallpaper_colors"
        private const val KEY_AMOLED = "amoled_dark"
        private const val KEY_DISPLAY_SIZE = "display_size"
        private const val KEY_FONT_PATH = "font_path"
        private const val KEY_FONT_NAME = "font_name"
        private const val KEY_ANIMATION_MODE = "animation_mode"
        private const val KEY_CARD_SHAPE = "card_shape"
        private const val KEY_SPACING = "spacing"
        private const val KEY_BACKGROUND = "background_hex"
        private const val KEY_CARD = "card_hex"
        private const val KEY_NAVIGATION = "navigation_style"

        fun load(preferences: SharedPreferences) = AppearanceSettings(
            themeMode = preferences.getString(KEY_THEME_MODE, THEME_SYSTEM) ?: THEME_SYSTEM,
            palette = preferences.getString(KEY_PALETTE, PALETTE_RYKO) ?: PALETTE_RYKO,
            colorStyle = preferences.getString(KEY_COLOR_STYLE, STYLE_EXPRESSIVE) ?: STYLE_EXPRESSIVE,
            customColorHex = preferences.getString(KEY_CUSTOM_COLOR, "#008F83") ?: "#008F83",
            useWallpaperColors = preferences.getBoolean(KEY_WALLPAPER_COLORS, false),
            amoledDark = preferences.getBoolean(KEY_AMOLED, false),
            displaySize = preferences.getString(KEY_DISPLAY_SIZE, DISPLAY_DEFAULT) ?: DISPLAY_DEFAULT,
            fontPath = preferences.getString(KEY_FONT_PATH, "") ?: "",
            fontName = preferences.getString(KEY_FONT_NAME, FONT_SYSTEM) ?: FONT_SYSTEM,
            animationMode = preferences.getString(KEY_ANIMATION_MODE, ANIMATION_FULL) ?: ANIMATION_FULL,
            cardShape = preferences.getString(KEY_CARD_SHAPE, SHAPE_DEFAULT) ?: SHAPE_DEFAULT,
            spacing = preferences.getString(KEY_SPACING, SPACING_COMFORTABLE) ?: SPACING_COMFORTABLE,
            backgroundHex = preferences.getString(KEY_BACKGROUND, "") ?: "",
            cardHex = preferences.getString(KEY_CARD, "") ?: "",
            navigationStyle = preferences.getString(KEY_NAVIGATION, NAV_DEFAULT) ?: NAV_DEFAULT,
        )

        fun seedColor(palette: String, customHex: String = "#008F83"): Color {
            val hex = when (palette) {
                PALETTE_PINK -> "#D96B91"
                PALETTE_BLUE -> "#397FC5"
                PALETTE_GREEN -> "#568A55"
                PALETTE_PURPLE -> "#9565B5"
                PALETTE_ORANGE -> "#D48635"
                PALETTE_RED -> "#C85D55"
                PALETTE_INDIGO -> "#626FB3"
                PALETTE_AMBER -> "#B97818"
                PALETTE_CYAN -> "#28A9B9"
                PALETTE_CUSTOM -> customHex
                else -> "#008F83"
            }
            return runCatching {
                Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
            }.getOrDefault(Color(0xFF008F83))
        }

        fun displayScale(size: String): Float = when (size) {
            DISPLAY_SMALL -> 0.90f
            DISPLAY_LARGE -> 1.10f
            DISPLAY_LARGER -> 1.20f
            else -> 1f
        }
    }
}
