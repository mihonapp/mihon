package com.ryko.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ryko.app.data.anilist.AniMedia
import com.ryko.app.data.anilist.EntryGenreCategory
import com.ryko.app.data.anilist.EntryGenreClassifier
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

private enum class EntryChartMode { Donut, Bar }
private val categoryColors = listOf(
    Color(0xFFFF4D6D), Color(0xFF00C2FF), Color(0xFFFF9F1C), Color(0xFF00D6A3),
    Color(0xFFB45CFF), Color(0xFFFF5ACD), Color(0xFF4D7CFE), Color(0xFFE7D000),
    Color(0xFFFF7043), Color(0xFF26C6DA), Color(0xFF9CCC00), Color(0xFFFF4081),
    Color(0xFF7C4DFF), Color(0xFF00BFA5), Color(0xFFFFAB00)
)
private val categoryOrder = listOf("action", "adventure", "fantasy", "romance", "comedy", "drama",
    "sci-fi", "mystery", "horror", "supernatural", "slice-of-life", "sports", "thriller", "music", "magical-girl")
private fun colorFor(category: EntryGenreCategory): Color =
    categoryColors[categoryOrder.indexOf(category.id).coerceAtLeast(0) % categoryColors.size]

@Composable
fun GenreAnalyticsCard(media: AniMedia) {
    val categories = remember(media.id, media.genres, media.tags) {
        EntryGenreClassifier.classify(media.genres, media.tags)
    }
    val enoughData = categories.isNotEmpty() && categories.sumOf { it.matchedTags.size } >= 2
    var mode by remember(media.id) { mutableStateOf(EntryChartMode.Donut) }
    var selectedId by remember(media.id) { mutableStateOf<String?>(null) }
    val selected = categories.firstOrNull { it.id == selectedId } ?: categories.firstOrNull()
    val total = categories.sumOf { it.score.toDouble() }.toFloat().coerceAtLeast(0.001f)

    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Genre Distribution", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Estimated from this entry’s AniList genres and tags",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!enoughData) {
                Text(
                    if (media.genres.isEmpty() && media.tags.isEmpty())
                        "AniList has not provided genre or tag information for this title."
                    else "There are not enough relevant tags to create a reliable chart yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    FilterChip(selected = mode == EntryChartMode.Donut, onClick = { mode = EntryChartMode.Donut },
                        label = { Text("Donut") }, leadingIcon = { Icon(Icons.Filled.DonutLarge, null, Modifier.size(17.dp)) })
                    FilterChip(selected = mode == EntryChartMode.Bar, onClick = { mode = EntryChartMode.Bar },
                        label = { Text("Bar") }, leadingIcon = { Icon(Icons.Filled.BarChart, null, Modifier.size(17.dp)) })
                }
                if (mode == EntryChartMode.Donut) {
                    EntryDonut(categories, total, selected?.id) { selectedId = it }
                } else {
                    val maxScore = categories.maxOf { it.score }.coerceAtLeast(0.001f)
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        categories.forEach { category ->
                            val animated by animateFloatAsState(category.score / maxScore, spring(), label = "entry-genre-bar")
                            Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { selectedId = category.id },
                                color = if (selected?.id == category.id) colorFor(category).copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(9.dp).background(colorFor(category), CircleShape))
                                        Text(category.label, Modifier.weight(1f).padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
                                        Text(String.format("%.0f%%", category.score / total * 100f), style = MaterialTheme.typography.labelMedium)
                                    }
                                    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                        Box(Modifier.fillMaxWidth(animated).height(8.dp).clip(CircleShape).background(colorFor(category)))
                                    }
                                }
                            }
                        }
                    }
                }
                selected?.let { category ->
                    Surface(color = colorFor(category).copy(alpha = 0.13f), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(category.label, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                Text(String.format("%.0f%% relative match", category.score / total * 100f),
                                    style = MaterialTheme.typography.labelLarge, color = colorFor(category))
                            }
                            Text("Matched AniList tags / genres: " + category.matchedTags.joinToString(", "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text("Relative classification scores · not official AniList percentages",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EntryDonut(categories: List<EntryGenreCategory>, total: Float, selectedId: String?, onSelect: (String) -> Unit) {
    val selected = categories.firstOrNull { it.id == selectedId } ?: categories.firstOrNull()
    val latestOnSelect by rememberUpdatedState(onSelect)
    Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(212.dp).pointerInput(categories, total) {
            detectTapGestures { point ->
                val center = Offset(size.width / 2f, size.height / 2f)
                val dx = point.x - center.x
                val dy = point.y - center.y
                val radius = sqrt(dx * dx + dy * dy)
                val outerRadius = minOf(size.width, size.height) * 0.49f
                val innerRadius = minOf(size.width, size.height) * 0.29f
                if (radius in innerRadius..outerRadius) {
                    val angle = ((atan2(dy, dx) * 180f / PI.toFloat()) + 450f) % 360f
                    var start = 0f
                    categories.forEach { category ->
                        val sweep = category.score / total * 360f
                        if (angle >= start && angle < start + sweep) {
                            latestOnSelect(category.id)
                            return@detectTapGestures
                        }
                        start += sweep
                    }
                }
            }
        }) {
            var start = -90f
            categories.forEach { category ->
                val sweep = category.score / total * 360f
                val isSelected = category.id == selected?.id
                val color = colorFor(category).copy(alpha = if (selected == null || isSelected) 1f else 0.48f)
                drawArc(
                    color = color,
                    startAngle = start,
                    sweepAngle = (sweep - 1.8f).coerceAtLeast(0.8f),
                    useCenter = false,
                    style = Stroke(width = (if (isSelected) 34.dp else 25.dp).toPx(), cap = StrokeCap.Round)
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(selected?.label ?: "Genres", style = MaterialTheme.typography.labelMedium,
                color = selected?.let { colorFor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold)
            Text(selected?.let { String.format("%.0f%%", it.score / total * 100f) } ?: "0%",
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Text("tap a segment", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}