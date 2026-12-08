package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniMediaStats
import java.text.NumberFormat
import java.util.Locale

@Composable
fun MediaStatsSection(mediaId: Int, isManga: Boolean) {
    var stats by remember(mediaId) { mutableStateOf<AniMediaStats?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            stats = AniListClient.mediaStats(mediaId)
        } catch (e: Exception) {
            error = e.message ?: "Unable to load title statistics."
        } finally {
            loading = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when {
            loading -> Text("Loading statistics…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
            stats == null || (stats!!.rankings.isEmpty() && stats!!.trends.isEmpty() &&
                stats!!.scoreDistribution.isEmpty() && stats!!.statusDistribution.isEmpty()) ->
                Text("No statistics are available for this title yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> {
                val value = stats!!
                if (value.rankings.isNotEmpty()) {
                    StatsCard(title = "Rankings") {
                        value.rankings.take(8).forEach { ranking ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("#${ranking.rank} · ${ranking.context.ifBlank { ranking.type }}")
                                Text(listOfNotNull(ranking.season, ranking.year?.toString()).joinToString(" "),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (value.trends.isNotEmpty()) {
                    StatsCard(title = if (isManga) "Popularity trends" else "Episode & watcher trends") {
                        value.trends.takeLast(10).asReversed().forEach { point ->
                            val label = point.episode?.let { "Episode $it" } ?: "Activity"
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, fontWeight = FontWeight.Medium)
                                    Text("Trending ${NumberFormat.getIntegerInstance(Locale.US).format(point.trending)}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (point.averageScore != null) {
                                    Text("Average score ${point.averageScore}% · Watching ${point.watching ?: "—"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else if (point.watching != null) {
                                    Text("Reading / watching ${NumberFormat.getIntegerInstance(Locale.US).format(point.watching)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                if (value.scoreDistribution.isNotEmpty()) {
                    StatsCard(title = "Score distribution") {
                        val max = value.scoreDistribution.maxOfOrNull { it.amount }?.coerceAtLeast(1) ?: 1
                        value.scoreDistribution.sortedBy { it.score }.forEach { slice ->
                            DistributionRow("${slice.score}/100", slice.amount, max)
                        }
                    }
                }
                if (value.statusDistribution.isNotEmpty()) {
                    StatsCard(title = if (isManga) "Reading status" else "Watching status") {
                        val max = value.statusDistribution.maxOfOrNull { it.amount }?.coerceAtLeast(1) ?: 1
                        value.statusDistribution.forEach { slice ->
                            DistributionRow(slice.status.replace('_', ' ').lowercase()
                                .replaceFirstChar { it.uppercase() }, slice.amount, max)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun DistributionRow(label: String, amount: Int, maximum: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(NumberFormat.getIntegerInstance(Locale.US).format(amount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(
            progress = { amount.toFloat() / maximum.toFloat() },
            modifier = Modifier.fillMaxWidth().height(7.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}
