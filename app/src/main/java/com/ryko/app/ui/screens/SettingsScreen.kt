package com.ryko.app.ui.screens

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.unit.dp
import com.ryko.app.ui.theme.AppearanceSettings
import java.io.File
import java.util.Locale

private data class PaletteOption(val name: String, val color: Color)

private val paletteOptions = listOf(
    PaletteOption(AppearanceSettings.PALETTE_DYNAMIC, Color(0xFF9BB9F2)),
    PaletteOption(AppearanceSettings.PALETTE_PINK, Color(0xFFE99AAE)),
    PaletteOption(AppearanceSettings.PALETTE_BLUE, Color(0xFF83B4E8)),
    PaletteOption(AppearanceSettings.PALETTE_GREEN, Color(0xFF8DBA8C)),
    PaletteOption(AppearanceSettings.PALETTE_PURPLE, Color(0xFFB58DB9)),
    PaletteOption(AppearanceSettings.PALETTE_ORANGE, Color(0xFFE4A45D)),
    PaletteOption(AppearanceSettings.PALETTE_TEAL, Color(0xFF55B5A8)),
    PaletteOption(AppearanceSettings.PALETTE_RED, Color(0xFFD98278)),
    PaletteOption(AppearanceSettings.PALETTE_INDIGO, Color(0xFF858FC8)),
    PaletteOption(AppearanceSettings.PALETTE_AMBER, Color(0xFFD0A04B)),
    PaletteOption(AppearanceSettings.PALETTE_CYAN, Color(0xFF69BDCD)),
    PaletteOption(AppearanceSettings.PALETTE_CUSTOM, Color(0xFF9CA3AF)),
)

private data class StyleOption(val id: String, val title: String, val subtitle: String)

private val styleOptions = listOf(
    StyleOption(AppearanceSettings.STYLE_TONAL_SPOT, "Tonal Spot", "Calm, balanced colours"),
    StyleOption(AppearanceSettings.STYLE_NEUTRAL, "Neutral", "Subtle, grayscale-leaning"),
    StyleOption(AppearanceSettings.STYLE_VIBRANT, "Vibrant", "Bold, most colourful"),
    StyleOption(AppearanceSettings.STYLE_EXPRESSIVE, "Expressive", "Playful, diverse hues"),
    StyleOption(AppearanceSettings.STYLE_RAINBOW, "Rainbow", "Varied hue spectrum"),
    StyleOption(AppearanceSettings.STYLE_FRUIT_SALAD, "Fruit Salad", "Colourful, lively mix"),
    StyleOption(AppearanceSettings.STYLE_MONOCHROME, "Monochrome", "Pure black, white, grey"),
    StyleOption(AppearanceSettings.STYLE_FIDELITY, "Fidelity", "Preserves source colour"),
    StyleOption(AppearanceSettings.STYLE_CONTENT, "Content", "Harmonises with content"),
    StyleOption(AppearanceSettings.STYLE_CMF, "CMF", "One hue, tinted surfaces"),
)

@Composable
fun SettingsScreen(
    settings: AppearanceSettings,
    onSettingsChange: (AppearanceSettings) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val wallpaperColorsSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var showColorDialog by remember { mutableStateOf(false) }
    var customHex by remember(settings.customColorHex) { mutableStateOf(settings.customColorHex) }
    var fontError by remember { mutableStateOf<String?>(null) }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val imported = importFont(context, uri)
            if (imported != null) {
                onSettingsChange(settings.copy(fontPath = imported.first, fontName = imported.second))
                fontError = null
            } else {
                fontError = "This font couldn't be imported. Choose a valid .ttf or .otf file."
            }
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(onClick = onBack, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(46.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                Column {
                    Text("Appearance", style = MaterialTheme.typography.headlineMedium)
                    Text("Make Ryko look the way you like", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            SettingsHeading("Theme")
            SettingsCard {
                Text("App theme", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }

            SettingsHeading("Colour")
            SettingsCard {
                Text("Choose your colour", style = MaterialTheme.typography.titleMedium)
                paletteOptions.chunked(4).forEach { rowOptions ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowOptions.forEach { option ->
                            Column(
                                modifier = Modifier.weight(1f).padding(vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Surface(
                                    onClick = {
                                        when (option.name) {
                                            AppearanceSettings.PALETTE_DYNAMIC -> onSettingsChange(settings.copy(palette = option.name, useWallpaperColors = true))
                                            AppearanceSettings.PALETTE_CUSTOM -> {
                                                customHex = settings.customColorHex
                                                showColorDialog = true
                                            }
                                            else -> onSettingsChange(settings.copy(palette = option.name, useWallpaperColors = false))
                                        }
                                    },
                                    shape = RoundedCornerShape(19.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.size(66.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Box(Modifier.size(43.dp).clip(CircleShape).background(
                                            if (option.name == AppearanceSettings.PALETTE_CUSTOM && settings.palette == AppearanceSettings.PALETTE_CUSTOM) {
                                                AppearanceSettings.seedColor(settings.palette, settings.customColorHex)
                                            } else option.color
                                        ))
                                        val selected = (settings.palette == option.name) || (option.name == AppearanceSettings.PALETTE_DYNAMIC && settings.useWallpaperColors)
                                        if (selected) Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.White)
                                        if (option.name == AppearanceSettings.PALETTE_CUSTOM) {
                                            Icon(Icons.Filled.Palette, contentDescription = "Custom colour", tint = Color.White)
                                        }
                                    }
                                }
                                Text(option.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                        repeat(4 - rowOptions.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (settings.palette == AppearanceSettings.PALETTE_CUSTOM) {
                    Text("Custom: ${settings.customColorHex}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Colour style", style = MaterialTheme.typography.titleMedium)
                styleOptions.chunked(2).forEach { rowOptions ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowOptions.forEach { option ->
                            val selected = settings.colorStyle == option.id
                            Surface(
                                onClick = { onSettingsChange(settings.copy(colorStyle = option.id)) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    StyleSwatch(selected)
                                    Text(option.title, style = MaterialTheme.typography.titleSmall)
                                    Text(option.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (selected) Text("✓ Selected", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (rowOptions.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                SettingsSwitchRow(
                    title = "Wallpaper colours",
                    description = if (wallpaperColorsSupported) "Use colours from your Android wallpaper." else "Available on Android 12 and newer.",
                    checked = settings.useWallpaperColors,
                    enabled = wallpaperColorsSupported,
                    onCheckedChange = { onSettingsChange(settings.copy(useWallpaperColors = it, palette = if (it) AppearanceSettings.PALETTE_DYNAMIC else AppearanceSettings.PALETTE_RYKO)) },
                )
            }

            SettingsHeading("Display size")
            SettingsCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf(
                        AppearanceSettings.DISPLAY_SMALL to "Small",
                        AppearanceSettings.DISPLAY_DEFAULT to "Default",
                        AppearanceSettings.DISPLAY_LARGE to "Large",
                        AppearanceSettings.DISPLAY_LARGER to "Larger",
                    ).forEach { (value, label) ->
                        val selected = settings.displaySize == value
                        Surface(
                            onClick = { onSettingsChange(settings.copy(displaySize = value)) },
                            modifier = Modifier.weight(1f).height(104.dp),
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Text("Aa", style = when (value) {
                                    AppearanceSettings.DISPLAY_SMALL -> MaterialTheme.typography.titleLarge
                                    AppearanceSettings.DISPLAY_DEFAULT -> MaterialTheme.typography.headlineSmall
                                    AppearanceSettings.DISPLAY_LARGE -> MaterialTheme.typography.headlineMedium
                                    else -> MaterialTheme.typography.displaySmall
                                })
                                Text(label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Text("Scales text and interface dimensions throughout Ryko. Your phone's own display and font settings still apply.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SettingsHeading("Font family")
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.FontDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(settings.fontName, style = MaterialTheme.typography.titleMedium)
                        Text(if (settings.fontPath.isBlank()) "Default Android font" else "Imported font · saved on this device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (settings.fontPath.isNotBlank()) {
                        IconButtonText("Remove") { onSettingsChange(settings.copy(fontPath = "", fontName = AppearanceSettings.FONT_SYSTEM)) }
                    }
                }
                Text("The quick brown fox jumps over the lazy dog", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { fontPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.FontDownload, contentDescription = null)
                    Text(" Import font file")
                }
                Text("Supports .ttf and .otf files. Imported fonts are copied into Ryko's private storage.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                fontError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }

            SettingsHeading("More appearance")
            SettingsCard {
                SettingsSwitchRow(
                    title = "Pure black in dark mode",
                    description = "Use true black backgrounds when Dark theme is active.",
                    checked = settings.amoledDark,
                    enabled = true,
                    onCheckedChange = { onSettingsChange(settings.copy(amoledDark = it)) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Animations", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(
                    listOf("Full" to AppearanceSettings.ANIMATION_FULL, "Reduced" to AppearanceSettings.ANIMATION_REDUCED, "Off" to AppearanceSettings.ANIMATION_OFF),
                    settings.animationMode,
                ) { onSettingsChange(settings.copy(animationMode = it)) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Card shape", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(
                    listOf("Default" to AppearanceSettings.SHAPE_DEFAULT, "Rounded" to AppearanceSettings.SHAPE_ROUNDED, "Extra" to AppearanceSettings.SHAPE_EXTRA_ROUNDED),
                    settings.cardShape,
                ) { onSettingsChange(settings.copy(cardShape = it)) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Interface spacing", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(
                    listOf("Compact" to AppearanceSettings.SPACING_COMPACT, "Comfortable" to AppearanceSettings.SPACING_COMFORTABLE),
                    settings.spacing,
                ) { onSettingsChange(settings.copy(spacing = it)) }
            }

            TextButton(
                onClick = { onSettingsChange(AppearanceSettings()) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 28.dp),
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = null)
                Text("  Reset appearance")
            }
        }
    }

    if (showColorDialog) {
        AlertDialog(
            onDismissRequest = { showColorDialog = false },
            title = { Text("Custom colour") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = customHex,
                        onValueChange = { customHex = it.uppercase(Locale.ROOT) },
                        label = { Text("HEX colour") },
                        placeholder = { Text("#008F83") },
                        singleLine = true,
                    )
                    val preview = runCatching { Color(android.graphics.Color.parseColor(if (customHex.startsWith("#")) customHex else "#$customHex")) }.getOrNull()
                    preview?.let { Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(it)) }
                    Text("Enter a HEX value such as #008F83.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val valid = runCatching { android.graphics.Color.parseColor(if (customHex.startsWith("#")) customHex else "#$customHex") }.isSuccess
                    if (valid) {
                        val normalized = if (customHex.startsWith("#")) customHex else "#$customHex"
                        onSettingsChange(settings.copy(palette = AppearanceSettings.PALETTE_CUSTOM, customColorHex = normalized, useWallpaperColors = false))
                        showColorDialog = false
                    }
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showColorDialog = false }) { Text("Cancel") } },
        )
    }
}

private fun importFont(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val displayName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: "Custom font"
    val extension = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (extension !in setOf("ttf", "otf")) return null
    val fontsDir = File(context.filesDir, "appearance-fonts").apply { mkdirs() }
    val target = File(fontsDir, "ryko-font.$extension")
    context.contentResolver.openInputStream(uri)?.use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    } ?: return null
    FontFamily(Font(target))
    target.absolutePath to displayName.substringBeforeLast('.')
}.getOrNull()

@Composable
private fun SettingsHeading(text: String) {
    Text(text, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun SettingsCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp), content = content)
    }
}

@Composable
private fun ThemeChoice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(46.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun StyleSwatch(selected: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant)
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth(0.8f).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
            Box(Modifier.fillMaxWidth(0.55f).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
        }
        Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primaryContainer))
    }
}

@Composable
private fun SettingsSwitchRow(title: String, description: String, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun ChoiceRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        options.forEach { (label, value) ->
            ThemeChoice(label, selected == value, Modifier.weight(1f)) { onSelect(value) }
        }
    }
}

@Composable
private fun IconButtonText(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.Filled.DeleteOutline, contentDescription = null)
        Text(label)
    }
}
