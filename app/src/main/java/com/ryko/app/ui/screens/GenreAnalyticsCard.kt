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
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
private enum class GenreSortMode { Popularity, Alphabetical }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GenreAnalyticsCard(initialType: String) {
    var selectedType by remember { mutableStateOf(if (initialType.equals("ANIME", true)) "ANIME" else "MANGA") }
    var chartMode by remember { mutableStateOf(GenreChartMode.Donut) }
    var sortMode by remember { mutableStateOf(GenreSortMode.Popularity) }
    var search by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }
    var forceRefreshNext by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var progressPage by remember { mutableIntStateOf(0) }
    var totalPages by remember { mutableIntStateOf(1) }
    var result by remember { mutableStateOf<GenreStatisticsLoad?>(null) }

    LaunchedEffect(selectedType, retryKey) {
        val shouldForceRefresh = forceRefreshNext
        forceRefreshNext = false
        loading = true
        progressPage = 0
        totalPages = 1
        result = null
        val loaded = GenreStatisticsRepository.load(selectedType, forceRefresh = shouldForceRefresh) { page, total ->
            progressPage = page
            totalPages = total
        }
        result = loaded
        selectedGenre = loaded.statistics.statistics.firstOrNull()?.colorKey
        loading = false
    }

    val statistics = result?.statistics
    val allGenres = statistics?.statistics.orEmpty()
    val filtered = allGenres.filter {
        search.isBlank() || it.genreName.contains(search.trim(), ignoreCase = true)
    }.let { list ->
        when (sortMode) {
            GenreSortMode.Popularity -> list.sortedWith(compareByDescending<GenreStatistic> { it.titleCount }.thenBy { it.genreName })
            GenreSortMode.Alphabetical -> list.sortedBy { it.genreName.lowercase() }
        }
    }
    val visibleGenres = if (showAll) filtered else filtered.take(6)
    val selected = allGenres.firstOrNull { it.colorKey == selectedGenre } ?: allGenres.firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Filled.Style, null, Modifier.padding(9.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text("Genre Analytics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Catalogue-wide genre statistics", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { forceRefreshNext = true; retryKey++ }, enabled = !loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh genre statistics")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selectedType == "ANIME", onClick = {
                    if (selectedType != "ANIME") { selectedType = "ANIME"; showAll = false; search = "" }
                }, label = { Text("Anime") })
                FilterChip(selected = selectedType == "MANGA", onClick = {
                    if (selectedType != "MANGA") { selectedType = "MANGA"; showAll = false; search = "" }
                }, label = { Text("Manga") })
            }

            if (loading && statistics == null) {
                Column(Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoadingIndicator()
                    Text(
                        if (progressPage == 0) "Loading catalogue genres…"
                        else "Analysing page " + progressPage + " of " + totalPages,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text("The first full scan may take a while. Downloaded pages are cached.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            } else if (statistics == null || statistics.totalTitles == 0) {
                Text(result?.error ?: "No catalogue data is available yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { retryKey++ }, enabled = !loading) { Text("Try again") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryTile("Titles", statistics.totalTitles.toString(), Icons.Filled.LibraryBooks,
                        Color(0xFF42C8F5), Modifier.weight(1f))
                    SummaryTile("Genres", statistics.totalGenres.toString(), Icons.Filled.Style,
                        Color(0xFFB69CFF), Modifier.weight(1f))
                    SummaryTile("Top genre", statistics.topGenre ?: "—", Icons.Filled.EmojiEvents,
                        Color(0xFFFFA36B), Modifier.weight(1f))
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Genre distribution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = chartMode == GenreChartMode.Donut,
                            onClick = { chartMode = GenreChartMode.Donut },
                            label = { Icon(Icons.Filled.DonutLarge, "Donut chart", Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = chartMode == GenreChartMode.Bar,
                            onClick = { chartMode = GenreChartMode.Bar },
                            label = { Icon(Icons.Filled.BarChart, "Bar chart", Modifier.size(16.dp)) }
                        )
                    }
                }

                if (chartMode == GenreChartMode.Donut) {
                    DonutGenreChart(
                        genres = allGenres,
                        selectedKey = selected?.colorKey,
                        onSelect = { selectedGenre = it }
                    )
                    Text(
                        "Each title can have multiple genres. Percentages show the share of titles tagged with each genre, so they can add up to more than 100%. Donut slices show each genre's share of all genre assignments.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text("Bars compare unique titles tagged with each genre.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                selected?.let { GenreSelectionSummary(it) }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it; showAll = false },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    placeholder = { Text("Search genres") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = sortMode == GenreSortMode.Popularity,
                        onClick = { sortMode = GenreSortMode.Popularity }, label = { Text("Popular") })
                    FilterChip(selected = sortMode == GenreSortMode.Alphabetical,
                        onClick = { sortMode = GenreSortMode.Alphabetical }, label = { Text("A–Z") })
                }

                visibleGenres.forEach { genre ->
                    GenreListRow(
                        genre = genre,
                        maxCount = (allGenres.maxOfOrNull { it.titleCount } ?: 1).coerceAtLeast(1),
                        selected = genre.colorKey == selected?.colorKey,
                        onClick = { selectedGenre = genre.colorKey }
                    )
                }
                if (filtered.size > 6) {
                    Text(
                        if (showAll) "Show less" else "Show all " + filtered.size + " genres",
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .clickable { showAll = !showAll }.padding(10.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (result?.isComplete == false) {
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Partial catalogue statistics", fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer)
                            Text(
                                "Loaded " + result?.pagesLoaded + " of " + result?.totalPages + " pages. " +
                                    (result?.error ?: "The catalogue scan did not finish."),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(onClick = { retryKey++ }) { Text("Retry full scan") }
                        }
                    }
                } else {
                    Text("Complete AniList catalogue scan • " + statistics.totalTitles + " unique titles",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SummaryTile(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            Text(selected?.titleCount?.toString() ?: genres.size.toString(),
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Text(if (selected == null) "categories" else "titles",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GenreSelectionSummary(genre: GenreStatistic) {
    Surface(color = genreColor(genre.colorKey).copy(alpha = 0.14f), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(genre.genreName, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(genre.titleCount.toString() + " unique titles", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("%.1f%%".format(genre.percentage), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold, color = genreColor(genre.colorKey))
        }
    }
}

@Composable
private fun GenreListRow(
    genre: GenreStatistic,
    maxCount: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val target = genre.titleCount.toFloat() / maxCount
    val animated by animateFloatAsState(targetValue = target, animationSpec = spring(), label = "genre-bar")
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        color = if (selected) genreColor(genre.colorKey).copy(alpha = 0.12f)
            else MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(10.dp).background(genreColor(genre.colorKey), CircleShape))
                    Text(genre.genreName, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(genre.titleCount.toString() + " · " + "%.1f%%".format(genre.percentage),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(animated).height(9.dp).clip(CircleShape)
                    .background(genreColor(genre.colorKey)))
            }
        }
    }
}
