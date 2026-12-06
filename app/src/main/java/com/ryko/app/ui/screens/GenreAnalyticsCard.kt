package com.ryko.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryko.app.data.anilist.GenreStatistic
import com.ryko.app.data.anilist.GenreStatisticsLoad
import com.ryko.app.data.anilist.GenreStatisticsRepository
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

private enum class GenreChartMode { Donut, Bar }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GenreAnalyticsCard(initialType: String) {
    val mediaType = remember(initialType) {
        if (initialType.equals("ANIME", true)) "ANIME" else "MANGA"
    }
    var chartMode by remember { mutableStateOf(GenreChartMode.Donut) }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }
    var forceRefreshNext by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var progressPage by remember { mutableIntStateOf(0) }
    var totalPages by remember { mutableIntStateOf(1) }
    var result by remember { mutableStateOf<GenreStatisticsLoad?>(null) }

    LaunchedEffect(mediaType, retryKey) {
        val shouldForceRefresh = forceRefreshNext
        forceRefreshNext = false
        loading = true
        progressPage = 0
        totalPages = 1
        if (shouldForceRefresh) result = null
        val loaded = GenreStatisticsRepository.load(
            type = mediaType,
            forceRefresh = shouldForceRefresh,
            onProgress = { page, total ->
                progressPage = page
                totalPages = total.coerceAtLeast(1)
            },
            onPartial = { partial ->
                result = partial
                if (selectedGenre == null) {
                    selectedGenre = partial.statistics.statistics.firstOrNull()?.colorKey
                }
            }
        )
        result = loaded
        selectedGenre = selectedGenre?.takeIf { key ->
            loaded.statistics.statistics.any { it.colorKey == key }
        } ?: loaded.statistics.statistics.firstOrNull()?.colorKey
        loading = false
    }

    val stats = result?.statistics
    val genres = stats?.statistics.orEmpty()
    val selected = genres.firstOrNull { it.colorKey == selectedGenre } ?: genres.firstOrNull()
    val progress = if (totalPages > 0) (progressPage.toFloat() / totalPages).coerceIn(0f, 1f) else 0f

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Genre Statistics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                if (mediaType == "ANIME") "Anime catalogue" else "Manga catalogue",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (loading) {
                if (genres.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LoadingIndicator()
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Loading catalogue genres…", fontWeight = FontWeight.Medium)
                            Text("Cached pages are reused automatically.", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("Updating catalogue · page $progressPage of $totalPages",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (genres.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = chartMode == GenreChartMode.Donut,
                        onClick = { chartMode = GenreChartMode.Donut },
                        label = { Text("Donut") },
                        leadingIcon = { Icon(Icons.Filled.DonutLarge, null, Modifier.size(17.dp)) }
                    )
                    FilterChip(
                        selected = chartMode == GenreChartMode.Bar,
                        onClick = { chartMode = GenreChartMode.Bar },
                        label = { Text("Bar") },
                        leadingIcon = { Icon(Icons.Filled.BarChart, null, Modifier.size(17.dp)) }
                    )
                }

                if (chartMode == GenreChartMode.Donut) {
                    DonutGenreChart(genres, selected?.colorKey) { selectedGenre = it }
                } else {
                    GenreBarChart(genres, selected?.colorKey) { selectedGenre = it }
                }

                selected?.let { GenreSelectionSummary(it) }

                Text(
                    if (result?.isComplete == true) {
                        "${stats?.totalTitles ?: 0} unique titles analysed"
                    } else {
                        "Partial results · ${stats?.totalTitles ?: 0} titles analysed so far"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!loading && result?.isComplete == false) {
                    Text(
                        result?.error ?: "The catalogue scan was interrupted. Cached pages are saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Button(onClick = { retryKey++ }) { Text("Resume scan") }
                }
            } else if (!loading) {
                Text(result?.error ?: "No catalogue data is available.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { retryKey++ }) { Text("Try again") }
            }
        }
    }
}

private val genrePalette = listOf(
    Color(0xFF9B7BFF), Color(0xFF35C5F4), Color(0xFFFF718F), Color(0xFF28C9A0),
    Color(0xFFFFA45B), Color(0xFF5D8DFF), Color(0xFFC0D94A), Color(0xFFEA79D5),
    Color(0xFF38B9B0), Color(0xFFFFD166), Color(0xFF8C9EFF), Color(0xFFFF8A65),
    Color(0xFFB08D57), Color(0xFF55A7A0), Color(0xFFD17BAA), Color(0xFF7B9E3C),
    Color(0xFFCC6B4A), Color(0xFF6F7FDB), Color(0xFFB85C9E), Color(0xFF4C9DCA)
)
private val knownGenreOrder = listOf(
    "action", "adventure", "comedy", "drama", "ecchi", "fantasy", "horror",
    "mahou shoujo", "mecha", "music", "mystery", "psychological", "romance",
    "sci-fi", "slice of life", "sports", "supernatural", "thriller"
)

private fun genreColor(key: String): Color {
    val knownIndex = knownGenreOrder.indexOf(key)
    val index = if (knownIndex >= 0) knownIndex else (key.hashCode() and Int.MAX_VALUE) % genrePalette.size
    return genrePalette[index]
}

@Composable
private fun DonutGenreChart(
    genres: List<GenreStatistic>,
    selectedKey: String?,
    onSelect: (String) -> Unit
) {
    val totalAssignments = genres.sumOf { it.titleCount }.coerceAtLeast(1)
    val selected = genres.firstOrNull { it.colorKey == selectedKey }
    Box(Modifier.fillMaxWidth().height(224.dp), contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier.size(210.dp).pointerInput(genres) {
                detectTapGestures { point ->
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val dx = point.x - center.x
                    val dy = point.y - center.y
                    val radius = sqrt(dx * dx + dy * dy)
                    val minDimension = minOf(size.width, size.height).toFloat()
                    if (radius >= minDimension * 0.25f && radius <= minDimension * 0.49f) {
                        val angle = ((atan2(dy, dx) * 180f / PI.toFloat()) + 450f) % 360f
                        var accumulated = 0f
                        genres.forEach { genre ->
                            val sweep = genre.titleCount.toFloat() / totalAssignments * 360f
                            if (angle >= accumulated && angle < accumulated + sweep) {
                                onSelect(genre.colorKey)
                                return@detectTapGestures
                            }
                            accumulated += sweep
                        }
                    }
                }
            }
        ) {
            var start = -90f
            val stroke = Stroke(width = 28.dp.toPx(), cap = StrokeCap.Butt)
            genres.forEach { genre ->
                val sweep = genre.titleCount.toFloat() / totalAssignments * 360f
                drawArc(
                    color = genreColor(genre.colorKey),
                    startAngle = start,
                    sweepAngle = (sweep - 1.2f).coerceAtLeast(0.8f),
                    useCenter = false,
                    style = stroke
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(selected?.genreName ?: "Genres", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(selected?.titleCount?.toString() ?: "0",
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Text("titles", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GenreBarChart(
    genres: List<GenreStatistic>,
    selectedKey: String?,
    onSelect: (String) -> Unit
) {
    val maxCount = (genres.maxOfOrNull { it.titleCount } ?: 1).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        genres.forEach { genre ->
            val selected = genre.colorKey == selectedKey
            val animated by animateFloatAsState(
                targetValue = genre.titleCount.toFloat() / maxCount,
                animationSpec = spring(),
                label = "genre-bar-${genre.colorKey}"
            )
            Surface(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(genre.colorKey) },
                color = if (selected) genreColor(genre.colorKey).copy(alpha = 0.13f)
                    else MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).background(genreColor(genre.colorKey), CircleShape))
                        Text(genre.genreName, modifier = Modifier.weight(1f).padding(start = 8.dp),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${genre.titleCount} · %.1f%%".format(genre.percentage),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth(animated).height(8.dp).clip(CircleShape)
                            .background(genreColor(genre.colorKey)))
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreSelectionSummary(genre: GenreStatistic) {
    Surface(color = genreColor(genre.colorKey).copy(alpha = 0.14f), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(genre.genreName, fontWeight = FontWeight.Bold)
                Text("${genre.titleCount} unique titles", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("%.1f%%".format(genre.percentage), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold, color = genreColor(genre.colorKey))
        }
    }
}
