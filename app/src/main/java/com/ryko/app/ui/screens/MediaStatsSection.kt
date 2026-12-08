package com.ryko.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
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

    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        when {
            loading -> Text("Loading statistics…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
            stats == null || stats!!.isEmpty() ->
                Text("No statistics are available for this title yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> {
                val value = stats!!
                if (value.rankings.isNotEmpty()) StatsCard("Rankings") {
                    value.rankings.forEach { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("#${item.rank} ${item.context.ifBlank { item.type.lowercase().replaceFirstChar(Char::uppercase) }}")
                            Text(
                                if (item.allTime) "All time" else listOfNotNull(item.season, item.year?.toString()).joinToString(" "),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (value.recentActivity.size >= 2) StatsCard("Activity per day") {
                    val peak = value.recentActivity.maxByOrNull { it.trending }
                    peak?.let {
                        Text("Peak activity · ${number(it.trending)}", style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(date(it.date), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val max = value.recentActivity.maxOf { it.trending }.coerceAtLeast(1)
                    Row(Modifier.fillMaxWidth().height(112.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        value.recentActivity.forEach { point ->
                            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.Bottom) {
                                LinearProgressIndicator(
                                    progress = { (point.trending.toFloat() / max).coerceIn(0f, 1f) },
                                    modifier = Modifier.height(76.dp).padding(horizontal = 2.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                                Text(date(point.date).take(5), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                val scores = value.airingProgression.filter { it.averageScore != null }
                if (scores.size >= 2) StatsCard("Score progression") {
                    val latest = scores.last()
                    Text("Latest score · Episode ${latest.episode}", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${latest.averageScore}", style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    scores.forEach { Text("Episode ${it.episode}  ·  ${it.averageScore}%") }
                }
                val watchers = value.airingProgression.filter { (it.inProgress ?: 0) > 0 }
                if (watchers.size >= 2) StatsCard("Watcher progression") {
                    watchers.forEach { Text("Episode ${it.episode}  ·  ${number(it.inProgress ?: 0)} watching") }
                }
                if (value.statusDistribution.any { it.amount > 0 }) StatsCard(if (isManga) "Reading status" else "Watching status") {
                    val max = value.statusDistribution.maxOf { it.amount }.coerceAtLeast(1)
                    value.statusDistribution.forEach { DistributionRow(
                        it.status.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase), it.amount, max
                    ) }
                }
                if (value.scoreDistribution.any { it.amount > 0 }) StatsCard("Score distribution") {
                    val max = value.scoreDistribution.maxOf { it.amount }.coerceAtLeast(1)
                    value.scoreDistribution.sortedBy { it.score }.forEach { DistributionRow("${it.score}/100", it.amount, max) }
                }
            }
        }
    }
}

private fun AniMediaStats.isEmpty() = rankings.isEmpty() && recentActivity.isEmpty() &&
    airingProgression.isEmpty() && scoreDistribution.isEmpty() && statusDistribution.isEmpty()

private fun number(value: Int) = NumberFormat.getIntegerInstance(Locale.US).format(value)
private fun date(seconds: Long) = runCatching {
    DateTimeFormatter.ofPattern("MMM d").withZone(ZoneOffset.UTC).format(Instant.ofEpochSecond(seconds))
}.getOrDefault("")

@Composable
private fun StatsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            Text(number(amount), style = MaterialTheme.typography.labelMedium,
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
