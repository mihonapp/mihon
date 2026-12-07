package com.ryko.app.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ryko.app.ui.theme.AppearanceSettings

private data class PaletteOption(val name: String, val color: Color)

private val paletteOptions = listOf(
    PaletteOption(AppearanceSettings.PALETTE_RYKO, Color(0xFF008F83)),
    PaletteOption(AppearanceSettings.PALETTE_OCEAN, Color(0xFF3688D8)),
    PaletteOption(AppearanceSettings.PALETTE_VIOLET, Color(0xFF8755C7)),
    PaletteOption(AppearanceSettings.PALETTE_EMERALD, Color(0xFF16866A)),
    PaletteOption(AppearanceSettings.PALETTE_ROSE, Color(0xFFD6537C)),
    PaletteOption(AppearanceSettings.PALETTE_AMBER, Color(0xFFB97818)),
)

@Composable
fun SettingsScreen(
    settings: AppearanceSettings,
    onSettingsChange: (AppearanceSettings) -> Unit,
    onBack: () -> Unit,
) {
    val wallpaperColorsSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                Column {
                    Text("Appearance", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Make Ryko look the way you like", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            SettingsHeading("Theme")
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(26.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("App theme", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeChoice("System", settings.themeMode == AppearanceSettings.THEME_SYSTEM, Modifier.weight(1f)) {
                            onSettingsChange(settings.copy(themeMode = AppearanceSettings.THEME_SYSTEM))
                        }
                        ThemeChoice("Light", settings.themeMode == AppearanceSettings.THEME_LIGHT, Modifier.weight(1f)) {
                            onSettingsChange(settings.copy(themeMode = AppearanceSettings.THEME_LIGHT))
                        }
                        ThemeChoice("Dark", settings.themeMode == AppearanceSettings.THEME_DARK, Modifier.weight(1f)) {
                            onSettingsChange(settings.copy(themeMode = AppearanceSettings.THEME_DARK))
                        }
                    }
                    Text(
                        "System follows your device setting. Light and Dark stay fixed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            SettingsHeading("Colour palette")
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(26.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Choose an accent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(17.dp),
                    ) {
                        paletteOptions.forEach { option ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Surface(
                                    onClick = {
                                        onSettingsChange(settings.copy(palette = option.name, useWallpaperColors = false))
                                    },
                                    shape = CircleShape,
                                    color = option.color,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (settings.palette == option.name && !settings.useWallpaperColors) {
                                            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.White)
                                        }
                                    }
                                }
                                Text(
                                    option.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (settings.palette == option.name) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (settings.palette == option.name) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Palette style", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeChoice("Expressive", settings.colorStyle == AppearanceSettings.STYLE_EXPRESSIVE, Modifier.weight(1f)) {
                            onSettingsChange(settings.copy(colorStyle = AppearanceSettings.STYLE_EXPRESSIVE))
                        }
                        ThemeChoice("Vibrant", settings.colorStyle == AppearanceSettings.STYLE_VIBRANT, Modifier.weight(1f)) {
                            onSettingsChange(settings.copy(colorStyle = AppearanceSettings.STYLE_VIBRANT))
                        }
                        ThemeChoice("Tonal", settings.colorStyle == AppearanceSettings.STYLE_TONAL_SPOT, Modifier.weight(1f)) {
                            onSettingsChange(settings.copy(colorStyle = AppearanceSettings.STYLE_TONAL_SPOT))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSwitchRow(
                        title = "Wallpaper colours",
                        description = if (wallpaperColorsSupported) {
                            "Use colours from your Android wallpaper."
                        } else {
                            "Available on Android 12 and newer."
                        },
                        checked = settings.useWallpaperColors,
                        enabled = wallpaperColorsSupported,
                        onCheckedChange = {
                            onSettingsChange(settings.copy(useWallpaperColors = it))
                        },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            SettingsHeading("Dark appearance")
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(26.dp),
            ) {
                SettingsSwitchRow(
                    modifier = Modifier.padding(16.dp),
                    title = "AMOLED black",
                    description = "Use true black backgrounds in Dark mode.",
                    checked = settings.amoledDark,
                    enabled = true,
                    onCheckedChange = { onSettingsChange(settings.copy(amoledDark = it)) },
                )
            }

            Spacer(Modifier.height(24.dp))
            Text(
                "Colour changes apply across the app. Your choices are saved on this device.",
                modifier = Modifier.padding(bottom = 28.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsHeading(text: String) {
    Text(
        text,
        modifier = Modifier.padding(bottom = 10.dp),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun ThemeChoice(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(46.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
