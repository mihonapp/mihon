package com.ryko.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val RykoDarkColors = darkColorScheme(
    primary = Color(0xFF75D9D1),
    onPrimary = Color(0xFF003734),
    secondary = Color(0xFFB2CCC8),
    background = Color(0xFF0D1213),
    surface = Color(0xFF151C1D),
    surfaceVariant = Color(0xFF263233),
    onBackground = Color(0xFFE1E9E8),
    onSurface = Color(0xFFE1E9E8),
)

private val RykoLightColors = lightColorScheme(
    primary = Color(0xFF006A65),
    onPrimary = Color.White,
    secondary = Color(0xFF416A66),
    background = Color(0xFFF6FAF9),
    surface = Color.White,
    surfaceVariant = Color(0xFFE0E9E7),
)

@Composable
fun RykoTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) RykoDarkColors else RykoLightColors,
        content = content,
    )
}
