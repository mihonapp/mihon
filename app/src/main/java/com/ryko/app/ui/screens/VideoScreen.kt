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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniListTokenStore
import com.ryko.app.data.anilist.AniListVideoFeedRepository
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
    onAniListConnect: () -> Unit,
) {
    val context = LocalContext.current
    var category by rememberSaveable { mutableStateOf("For You") }
    var results by remember { mutableStateOf<List<AniMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(true) }
    var needsAniListLogin by remember { mutableStateOf(false) }

    LaunchedEffect(category, refresh) {
        loading = true
        error = null
        loadingMore = false
        page = 1
        hasMore = true
        needsAniListLogin = false
        try {
            val rawFirstPage = when (category) {
                "For You" -> {
                    if (AniListTokenStore.read(context) == null) {
                        needsAniListLogin = true
                        AniListClient.discover("ANIME", "TRENDING_DESC", page = 1)
                    } else {
                        AniListVideoFeedRepository.personalized(context)
                    }
                }
                "Catalogue" -> AniListClient.discover("ANIME", "POPULARITY_DESC", page = 1)
                "Latest" -> AniListClient.discover("ANIME", "UPDATED_AT_DESC", page = 1)
                else -> AniListClient.discover("ANIME", "TRENDING_DESC", page = 1)
            }
            val firstPage = rawFirstPage.filter { youtubeVideoId(it.trailerUrl) != null }
            results = firstPage.distinctBy { it.id }
            hasMore = category != "For You" && rawFirstPage.size >= 18
        } catch (e: Exception) {
            error = e.message ?: "Unable to load anime trailers."
            results = emptyList()
        } finally {
            loading = false
        }
    }

    fun loadMore() {
        if (loadingMore || loading || !hasMore || category == "For You") return
        loadingMore = true
    }

    LaunchedEffect(loadingMore, category, page) {
        if (!loadingMore) return@LaunchedEffect
        try {
            val sort = when (category) {
                "Catalogue" -> "POPULARITY_DESC"
                "Latest" -> "UPDATED_AT_DESC"
                else -> "TRENDING_DESC"
            }
            val nextPage = page + 1
            val rawNext = AniListClient.discover("ANIME", sort, page = nextPage)
            val next = rawNext
                .filter { youtubeVideoId(it.trailerUrl) != null }
                .filterNot { candidate -> results.any { it.id == candidate.id } }
            results = results + next
            page = nextPage
            hasMore = rawNext.size >= 18
        } catch (e: Exception) {
            error = e.message ?: "Could not load more trailers."
        } finally {
            loadingMore = false
        }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Video", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("Anime trailers, selected for you", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { refresh++ }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh trailers")
            }
        }
        RykoConnectedButtonGroup(
            options = listOf("For You", "Catalogue", "Trending", "Latest"),
            selected = category,
            onSelect = { category = it },
        )

        if (needsAniListLogin) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Make this feed yours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Connect AniList to rank trailers using your anime genres and hide titles already in your list.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onAniListConnect) { Text("Connect AniList") }
                }
            }
        }

        when {
            loading && results.isEmpty() -> RykoLoadingState("Finding trailers", Modifier.weight(1f))
            error != null && results.isEmpty() -> RykoEmptyState(
                "Trailers unavailable", error.orEmpty(), Modifier.weight(1f),
            ) {
                Button(onClick = { refresh++ }) { Text("Retry") }
            }
            results.isEmpty() -> RykoEmptyState(
                "No embeddable trailers found",
                "AniList did not return supported YouTube trailer links for this group.",
                Modifier.weight(1f),
            )
            else -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(results, key = { it.id }) { media ->
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    ) {
                        Column {
                            Box {
                                if (media.cover.isNotBlank()) {
                                    AsyncImage(
                                        media.cover, media.title,
                                        Modifier.fillMaxWidth().height(190.dp),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Box(
                                        Modifier.fillMaxWidth().height(190.dp)
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                    )
                                }
                                FilledIconButton(
                                    onClick = {
                                        youtubeVideoId(media.trailerUrl)?.let { id ->
                                            val subtitle = listOf(media.format, media.year)
                                                .filter { it.isNotBlank() }.joinToString(" · ")
                                            onVideoClick(id, media.title, subtitle)
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.Center),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play trailer in Ryko")
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(media.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${media.format} · ${media.year} · Score ${media.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onMediaClick("anime", media.id.toString()) }) {
                                    Text("Details")
                                }
                            }
                        }
                    }
                }
                if (category != "For You" && hasMore) {
                    item(key = "load-more-trailers") {
                        OutlinedButton(
                            onClick = { loadMore() },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !loadingMore,
                        ) {
                            if (loadingMore) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (loadingMore) "Loading…" else "Load more trailers")
                        }
                    }
                }
                if (error != null && results.isNotEmpty()) {
                    item(key = "trailer-load-error") {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
