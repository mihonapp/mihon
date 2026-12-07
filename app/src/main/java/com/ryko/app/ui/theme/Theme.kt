package com.ryko.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.DynamicMaterialExpressiveTheme
import java.io.File

private fun shapeFor(settings: AppearanceSettings): Shapes {
    val radius = when (settings.cardShape) {
        AppearanceSettings.SHAPE_ROUNDED -> 24.dp
        AppearanceSettings.SHAPE_EXTRA_ROUNDED -> 32.dp
        else -> 20.dp
    }
    return Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(radius * 0.7f),
        medium = RoundedCornerShape(radius),
        large = RoundedCornerShape(radius + 8.dp),
        extraLarge = RoundedCornerShape(radius + 16.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RykoTheme(
    settings: AppearanceSettings,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDark = when (settings.themeMode) {
        AppearanceSettings.THEME_LIGHT -> false
        AppearanceSettings.THEME_DARK -> true
        else -> systemDark
    }

    val seedColor = remember(settings.palette, settings.customColorHex, settings.useWallpaperColors, isDark) {
        if (settings.useWallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDark) dynamicDarkColorScheme(context).primary
            else dynamicLightColorScheme(context).primary
        } else {
            AppearanceSettings.seedColor(settings.palette, settings.customColorHex)
        }
    }

    val paletteStyle = when (settings.colorStyle) {
        AppearanceSettings.STYLE_TONAL_SPOT -> PaletteStyle.TonalSpot
        AppearanceSettings.STYLE_NEUTRAL -> PaletteStyle.Neutral
        AppearanceSettings.STYLE_VIBRANT -> PaletteStyle.Vibrant
        AppearanceSettings.STYLE_RAINBOW -> PaletteStyle.Rainbow
        AppearanceSettings.STYLE_FRUIT_SALAD -> PaletteStyle.FruitSalad
        AppearanceSettings.STYLE_MONOCHROME -> PaletteStyle.Monochrome
        AppearanceSettings.STYLE_FIDELITY -> PaletteStyle.Fidelity
        AppearanceSettings.STYLE_CONTENT -> PaletteStyle.Content
        AppearanceSettings.STYLE_CMF -> PaletteStyle.Cmf()
        else -> PaletteStyle.Expressive
    }

    val baseDensity = LocalDensity.current
    val displayScale = AppearanceSettings.displayScale(settings.displaySize)
    val spacingScale = if (settings.spacing == AppearanceSettings.SPACING_COMPACT) 0.94f else 1f
    val scale = displayScale * spacingScale
    val scaledDensity = remember(baseDensity, scale) {
        Density(
            density = baseDensity.density * scale,
            fontScale = baseDensity.fontScale * scale,
        )
    }
    val customFontFamily = remember(settings.fontPath) {
        if (settings.fontPath.isNotBlank()) {
            runCatching { FontFamily(Font(File(settings.fontPath))) }.getOrNull()
        } else null
    }

    DynamicMaterialExpressiveTheme(
        seedColor = seedColor,
        isDark = isDark,
        isAmoled = settings.amoledDark && isDark,
        style = paletteStyle,
        shapes = shapeFor(settings),
        animate = settings.animationMode == AppearanceSettings.ANIMATION_FULL,
    ) {
        CompositionLocalProvider(
            LocalDensity provides scaledDensity,
            LocalTextStyle provides LocalTextStyle.current.merge(
                TextStyle(fontFamily = customFontFamily),
            ),
            content = content,
        )
    }
}
