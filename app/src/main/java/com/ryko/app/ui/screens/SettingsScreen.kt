package com.ryko.app.ui.screens

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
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
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
private data class OpenFontOption(val name: String, val url: String, val category: String)
private val openSourceFonts = listOf(
    OpenFontOption("Inter", "https://raw.githubusercontent.com/google/fonts/main/ofl/inter/Inter%5Bopsz,wght%5D.ttf", "Modern UI"),
    OpenFontOption("Roboto", "https://raw.githubusercontent.com/google/fonts/main/ofl/roboto/Roboto%5Bwdth,wght%5D.ttf", "Android classic"),
    OpenFontOption("Open Sans", "https://raw.githubusercontent.com/google/fonts/main/ofl/opensans/OpenSans%5Bwdth,wght%5D.ttf", "Readable"),
    OpenFontOption("Poppins", "https://raw.githubusercontent.com/google/fonts/main/ofl/poppins/Poppins%5Bwght%5D.ttf", "Geometric"),
    OpenFontOption("Montserrat", "https://raw.githubusercontent.com/google/fonts/main/ofl/montserrat/Montserrat%5Bwght%5D.ttf", "Headings"),
    OpenFontOption("Plus Jakarta Sans", "https://raw.githubusercontent.com/google/fonts/main/ofl/plusjakartasans/PlusJakartaSans%5Bwght%5D.ttf", "Modern UI"),
    OpenFontOption("Manrope", "https://raw.githubusercontent.com/google/fonts/main/ofl/manrope/Manrope%5Bwght%5D.ttf", "Minimal"),
    OpenFontOption("Nunito", "https://raw.githubusercontent.com/google/fonts/main/ofl/nunito/Nunito%5Bwght%5D.ttf", "Rounded"),
    OpenFontOption("Outfit", "https://raw.githubusercontent.com/google/fonts/main/ofl/outfit/Outfit%5Bwght%5D.ttf", "Display"),
    OpenFontOption("IBM Plex Sans", "https://raw.githubusercontent.com/google/fonts/main/ofl/ibmplexsans/IBMPlexSans%5Bwdth,wght%5D.ttf", "Professional"),
    OpenFontOption("JetBrains Mono", "https://raw.githubusercontent.com/google/fonts/main/ofl/jetbrainsmono/JetBrainsMono%5Bwght%5D.ttf", "Monospace"),
)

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    settings: AppearanceSettings,
    onSettingsChange: (AppearanceSettings) -> Unit,
    onBack: () -> Unit,
    onPrivateClick: () -> Unit = {},
    onExtensionsClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val wallpaperColorsSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var showColorDialog by remember { mutableStateOf(false) }
    var customHex by remember(settings.customColorHex) { mutableStateOf(settings.customColorHex) }
    var fontError by remember { mutableStateOf<String?>(null) }
    var downloadingFont by remember { mutableStateOf<String?>(null) }
    var fontStatus by remember { mutableStateOf<String?>(null) }
    val fontScope = rememberCoroutineScope()
    var backgroundHex by remember(settings.backgroundHex) { mutableStateOf(settings.backgroundHex) }
    var cardHex by remember(settings.cardHex) { mutableStateOf(settings.cardHex) }
    var fontExpanded by remember { mutableStateOf(false) }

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

            SettingsHeading("Privacy")
            SettingsCard {
                Surface(
                    onClick = onPrivateClick,
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.Lock, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("Private", style = MaterialTheme.typography.titleMedium)
                            Text("Open your private AniList entries with your phone screen lock.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Open", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            SettingsHeading("Manga")
            SettingsCard {
                Surface(
                    onClick = onExtensionsClick,
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.Extension, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("Manga extensions", style = MaterialTheme.typography.titleMedium)
                            Text("Add and manage trusted source repositories.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Open", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            SettingsHeading("Theme")
            SettingsCard {
                Text("App theme", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(
                    listOf("System" to AppearanceSettings.THEME_SYSTEM, "Light" to AppearanceSettings.THEME_LIGHT, "Dark" to AppearanceSettings.THEME_DARK),
                    settings.themeMode,
                ) { onSettingsChange(settings.copy(themeMode = it)) }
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
                ChoiceRow(
                    listOf("Small" to AppearanceSettings.DISPLAY_SMALL, "Default" to AppearanceSettings.DISPLAY_DEFAULT, "Large" to AppearanceSettings.DISPLAY_LARGE, "Larger" to AppearanceSettings.DISPLAY_LARGER),
                    settings.displaySize,
                ) { onSettingsChange(settings.copy(displaySize = it)) }
                Text("Scales text and interface dimensions throughout Ryko. Your phone's own display and font settings still apply.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SettingsHeading("Font family")
            SettingsCard {
                Surface(onClick = { fontExpanded = !fontExpanded }, color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Filled.FontDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(settings.fontName, style = MaterialTheme.typography.titleMedium)
                            Text(if (settings.fontPath.isBlank()) "System default font" else "Custom font selected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (fontExpanded) "Hide" else "Browse", color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text("The quick brown fox jumps over the lazy dog", style = MaterialTheme.typography.titleMedium)
                if (fontExpanded) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Open-source fonts", style = MaterialTheme.typography.titleMedium)
                    Text("Download once to keep fonts available offline.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    openSourceFonts.forEach { font ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) { Text(font.name, style = MaterialTheme.typography.titleSmall); Text(font.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            TextButton(onClick = { fontScope.launch { downloadingFont = font.name; fontStatus = null; val result = downloadOpenSourceFont(context, font); if (result != null) { onSettingsChange(settings.copy(fontPath = result.first, fontName = result.second)); fontStatus = font.name + " downloaded and applied." } else { fontStatus = "Download failed. Check your connection and retry." }; downloadingFont = null } }, enabled = downloadingFont == null) { Text(if (downloadingFont == font.name) "Downloading…" else if (settings.fontName == font.name) "Applied" else "Download") }
                        }
                    }
                    fontStatus?.let { Text(it, color = if (it.startsWith("Download failed")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                    Text("Inter, Roboto, Open Sans, Poppins, Montserrat, Plus Jakarta Sans, Manrope, Nunito, Outfit, IBM Plex Sans and JetBrains Mono. Each family retains its own open-source licence.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Your fonts", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*")) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Filled.FontDownload, contentDescription = null); Text(" Import .ttf / .otf font") }
                    if (settings.fontPath.isNotBlank()) TextButton(onClick = { onSettingsChange(settings.copy(fontPath = "", fontName = AppearanceSettings.FONT_SYSTEM)) }) { Icon(Icons.Filled.DeleteOutline, contentDescription = null); Text(" Remove selected font") }
                    Text("Imported fonts are copied into Ryko private storage.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    fontError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }

            SettingsHeading("Background and cards")
            SettingsCard {
                Text("App background", style = MaterialTheme.typography.titleMedium)
                ColorWheelPicker(backgroundHex) { backgroundHex = it; onSettingsChange(settings.copy(backgroundHex = it)) }
                Text("Card and surface colour", style = MaterialTheme.typography.titleMedium)
                ColorWheelPicker(cardHex) { cardHex = it; onSettingsChange(settings.copy(cardHex = it)) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { backgroundHex = ""; onSettingsChange(settings.copy(backgroundHex = "")) }, modifier = Modifier.weight(1f)) { Text("Reset background") }
                    TextButton(onClick = { cardHex = ""; onSettingsChange(settings.copy(cardHex = "")) }, modifier = Modifier.weight(1f)) { Text("Reset cards") }
                }
            }

            SettingsHeading("Navigation appearance")
            SettingsCard {
                Text("Bottom navigation style", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(
                    listOf("Default" to AppearanceSettings.NAV_DEFAULT, "Floating" to AppearanceSettings.NAV_PILL, "Minimal" to AppearanceSettings.NAV_MINIMAL),
                    settings.navigationStyle,
                ) { onSettingsChange(settings.copy(navigationStyle = it)) }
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

private suspend fun downloadOpenSourceFont(context: Context, option: OpenFontOption): Pair<String, String>? =
    withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL(option.url).openConnection()
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            val bytes = connection.getInputStream().use { it.readBytes() }
            if (bytes.size < 10000) return@runCatching null
            val fontsDir = File(context.filesDir, "appearance-fonts").apply { mkdirs() }
            val safeName = option.name.lowercase(Locale.ROOT).replace(" ", "-")
            val target = File(fontsDir, safeName + ".ttf")
            target.writeBytes(bytes)
            FontFamily(Font(target))
            target.absolutePath to option.name
        }.getOrNull()
    }

private fun importFont(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val displayName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: "Custom font"
    val extension = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (extension !in setOf("ttf", "otf")) return null
    val fontsDir = File(context.filesDir, "appearance-fonts").apply { mkdirs() }
    val target = File(fontsDir, "custom-" + System.currentTimeMillis() + ".$extension")
    context.contentResolver.openInputStream(uri)?.use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    } ?: return null
    FontFamily(Font(target))
    target.absolutePath to displayName.substringBeforeLast('.')
}.getOrNull()


@Composable
private fun ColorWheelPicker(selectedHex: String, onColorSelected: (String) -> Unit) {
    val selectedColor = remember(selectedHex) { runCatching { Color(android.graphics.Color.parseColor(if (selectedHex.startsWith("#")) selectedHex else "#" + selectedHex)) }.getOrDefault(Color(0xFF55B5A8)) }
    Canvas(Modifier.fillMaxWidth().height(220.dp).pointerInput(Unit) {
        detectTapGestures { point ->
            val cx = size.width / 2f; val cy = size.height / 2f
            val dx = point.x - cx; val dy = point.y - cy
            val radius = kotlin.math.sqrt(dx * dx + dy * dy)
            val maxRadius = minOf(size.width, size.height) * 0.46f
            if (radius <= maxRadius) {
                val hue = ((Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())) + 450.0) % 360.0).toFloat()
                val saturation = (radius / maxRadius).coerceIn(0.12f, 1f)
                val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f))
                onColorSelected(String.format(Locale.ROOT, "#%06X", 0xFFFFFF and argb))
            }
        }
    }) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxRadius = minOf(size.width, size.height) * 0.46f
        val rings = 18; val segments = 120; val stroke = maxRadius / rings + 1.2f
        for (ring in 0 until rings) {
            val saturation = (ring + 0.5f) / rings
            val radius = maxRadius * (ring + 0.5f) / rings
            for (segment in 0 until segments) {
                val hue = segment * 360f / segments
                val color = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f)))
                drawArc(color, hue - 90f, 360f / segments + 0.7f, false, Offset(center.x-radius, center.y-radius), androidx.compose.ui.geometry.Size(radius*2, radius*2), style = Stroke(stroke))
            }
        }
        drawCircle(selectedColor, maxRadius * 0.18f, center)
        drawCircle(Color.White, maxRadius * 0.18f, center, style = Stroke(3.dp.toPx()))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(selectedColor))
        Text(selectedHex.ifBlank { "Theme default" }, style = MaterialTheme.typography.labelLarge)
        Text("Tap the wheel to choose", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChoiceRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        options.forEachIndexed { index, (label, value) ->
            ToggleButton(
                checked = selected == value,
                onCheckedChange = { if (it) onSelect(value) },
                modifier = Modifier.weight(1f),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { Text(label, maxLines = 1) }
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
