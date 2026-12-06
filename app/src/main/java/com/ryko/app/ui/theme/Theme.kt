package com.ryko.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val RykoDarkColors = darkColorScheme(
    primary = Color(0xFF9ADBD4),
    onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF07534E),
    onPrimaryContainer = Color(0xFFB7F4EC),
    secondary = Color(0xFFB7CCC8),
    tertiary = Color(0xFFD8B9F7),
    background = Color(0xFF0B1011),
    surface = Color(0xFF11191A),
    surfaceVariant = Color(0xFF202B2C),
    onBackground = Color(0xFFE4ECEA),
    onSurface = Color(0xFFE4ECEA),
    onSurfaceVariant = Color(0xFFB9C9C6),
    outline = Color(0xFF71817E),
)

private val RykoLightColors = lightColorScheme(
    primary = Color(0xFF006A63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF9AF2E8),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFF496A66),
    tertiary = Color(0xFF72518D),
    background = Color(0xFFF5F8F7),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE0EAE8),
    onBackground = Color(0xFF171D1C),
    onSurface = Color(0xFF171D1C),
    onSurfaceVariant = Color(0xFF3F4D4A),
)

private val RykoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun RykoTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) RykoDarkColors else RykoLightColors,
        shapes = RykoShapes,
        content = content,
    )
}
