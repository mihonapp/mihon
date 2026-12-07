package com.ryko.app.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import com.materialkolor.material3.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle

private val RykoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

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

    val seedColor = remember(settings.palette, settings.useWallpaperColors, isDark) {
        if (settings.useWallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDark) dynamicDarkColorScheme(context).primary
            else dynamicLightColorScheme(context).primary
        } else {
            AppearanceSettings.seedColor(settings.palette)
        }
    }

    val paletteStyle = when (settings.colorStyle) {
        AppearanceSettings.STYLE_VIBRANT -> PaletteStyle.Vibrant
        AppearanceSettings.STYLE_TONAL_SPOT -> PaletteStyle.TonalSpot
        else -> PaletteStyle.Expressive
    }

    DynamicMaterialExpressiveTheme(
        seedColor = seedColor,
        isDark = isDark,
        isAmoled = settings.amoledDark,
        style = paletteStyle,
        shapes = RykoShapes,
        animate = true,
        content = content,
    )
}
