package com.ryko.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniMedia
import com.ryko.app.ui.components.RykoConnectedButtonGroup
import com.ryko.app.ui.components.RykoEmptyState
import com.ryko.app.ui.components.RykoLoadingState

private fun youtubeVideoId(rawUrl: String?): String? {
    if (rawUrl.isNullOrBlank()) return null
    return runCatching {
        val uri = Uri.parse(rawUrl)
        val host = uri.host.orEmpty().lowercase()
        val candidate = when {
            host == "youtu.be" -> uri.pathSegments.firstOrNull()
            host.endsWith("youtube.com") -> uri.getQueryParameter("v")
                ?: uri.pathSegments.let { parts ->
                    val marker = parts.indexOfFirst { it in listOf("embed", "shorts", "live") }
                    if (marker >= 0) parts.getOrNull(marker + 1) else null
                }
            else -> null
        }
        candidate?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }.getOrNull()
}

@Composable
fun VideoScreen(
    onMediaClick: (String, String) -> Unit,
    onVideoClick: (videoId: String, title: String, subtitle: String) -> Unit,
) {
    var category by rememberSaveable { mutableStateOf("Featured") }
    var results by remember { mutableStateOf<List<AniMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(category, refresh) {
        loading = true
        error = null
        try {
            val sort = when (category) {
                "Latest" -> "UPDATED_AT_DESC"
                "Popular" -> "POPULARITY_DESC"
                else -> "TRENDING_DESC"
            }
            results = AniListClient.discover("ANIME", sort, forceRefresh = refresh > 0)
                .filter { youtubeVideoId(it.trailerUrl) != null }
        } catch (e: Exception) {
            error = e.message ?: "Unable to load anime trailers."
            results = emptyList()
        } finally { loading = false }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Video", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("Watch anime trailers inside Ryko", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh trailers") }
        }
        RykoConnectedButtonGroup(
            options = listOf("Featured", "Latest", "Popular"),
            selected = category,
            onSelect = { category = it },
        )
        when {
            loading && results.isEmpty() -> RykoLoadingState("Finding trailers", Modifier.weight(1f))
            error != null && results.isEmpty() -> RykoEmptyState("Trailers unavailable", error.orEmpty(), Modifier.weight(1f)) {
                Button(onClick = { refresh++ }) { Text("Retry") }
            }
            results.isEmpty() -> RykoEmptyState(
                "No embeddable trailers found",
                "AniList did not return supported YouTube trailer links for this group.",
                Modifier.weight(1f),
            )
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(results, key = { it.id }) { media ->
                    Card(shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column {
                            Box {
                                if (media.cover.isNotBlank()) AsyncImage(media.cover, media.title,
                                    Modifier.fillMaxWidth().height(190.dp), contentScale = ContentScale.Crop)
                                else Box(Modifier.fillMaxWidth().height(190.dp)
                                    .background(MaterialTheme.colorScheme.secondaryContainer))
                                FilledIconButton(
                                    onClick = {
                                        youtubeVideoId(media.trailerUrl)?.let { id ->
                                            val subtitle = listOf(media.format, media.year)
                                                .filter { it.isNotBlank() }.joinToString(" · ")
                                            onVideoClick(id, media.title, subtitle)
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.Center),
                                ) { Icon(Icons.Filled.PlayArrow, contentDescription = "Play trailer in Ryko") }
                            }
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(media.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("${media.format} · ${media.year} · Score ${media.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = { onMediaClick("anime", media.id.toString()) }) { Text("Details") }
                            }
                        }
                    }
                }
            }
        }
    }
}
