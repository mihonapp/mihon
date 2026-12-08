package com.ryko.app.ui.screens
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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

private fun youtubeThumbnail(videoId: String): String =
    "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

@OptIn(ExperimentalMaterial3Api::class)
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

    LaunchedEffect(category, refresh) {
        loading = true
        error = null
        loadingMore = false
        page = 1
        hasMore = true
        try {
            val rawFirstPage = when (category) {
                "For You" -> if (AniListTokenStore.read(context) == null) {
                    AniListClient.discover("ANIME", "TRENDING_DESC", page = 1)
                } else AniListVideoFeedRepository.personalized(context)
                "Catalogue" -> AniListClient.discover("ANIME", "POPULARITY_DESC", page = 1)
                "Latest" -> AniListClient.discover("ANIME", "UPDATED_AT_DESC", page = 1)
                else -> AniListClient.discover("ANIME", "TRENDING_DESC", page = 1)
            }
            results = rawFirstPage.filter { youtubeVideoId(it.trailerUrl) != null }.distinctBy { it.id }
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

    LaunchedEffect(loadingMore, category) {
        if (!loadingMore) return@LaunchedEffect
        try {
            val sort = when (category) {
                "Catalogue" -> "POPULARITY_DESC"
                "Latest" -> "UPDATED_AT_DESC"
                else -> "TRENDING_DESC"
            }
            val nextPage = page + 1
            val rawNext = AniListClient.discover("ANIME", sort, page = nextPage)
            val next = rawNext.filter { youtubeVideoId(it.trailerUrl) != null }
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

    PullToRefreshBox(
        isRefreshing = loading && results.isNotEmpty(),
        onRefresh = { if (!loading) refresh++ },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "video-categories") {
                RykoConnectedButtonGroup(
                    options = listOf("For You", "Catalogue", "Trending", "Latest"),
                    selected = category,
                    onSelect = { category = it },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (loading && results.isEmpty()) {
                item(key = "video-loading") { RykoLoadingState("Finding trailers", Modifier.fillMaxWidth()) }
            } else if (error != null && results.isEmpty()) {
                item(key = "video-error") {
                    RykoEmptyState("Trailers unavailable", error.orEmpty(), Modifier.fillMaxWidth()) {
                        Button(onClick = { refresh++ }) { Text("Retry") }
                    }
                }
            } else if (results.isEmpty()) {
                item(key = "video-empty") {
                    RykoEmptyState("No embeddable trailers found",
                        "AniList did not return supported YouTube trailer links for this group.",
                        Modifier.fillMaxWidth())
                }
            } else {
                items(results, key = { it.id }) { media ->
                    val videoId = youtubeVideoId(media.trailerUrl)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    ) {
                        Column {
                            Box(
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                            ) {
                                if (videoId != null) {
                                    AsyncImage(
                                        model = youtubeThumbnail(videoId),
                                        contentDescription = "${media.title} YouTube trailer thumbnail",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                FilledIconButton(
                                    onClick = {
                                        if (videoId != null) {
                                            val subtitle = listOf(media.format, media.year)
                                                .filter { it.isNotBlank() }.joinToString(" · ")
                                            onVideoClick(videoId, media.title, subtitle)
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.Center),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play trailer in Ryko")
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(media.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${media.format} · ${media.year} · Score ${media.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onMediaClick("anime", media.id.toString()) }) { Text("Details") }
                            }
                        }
                    }
                }
                if (category != "For You" && hasMore) {
                    item(key = "load-more-trailers") {
                        OutlinedButton(onClick = { loadMore() }, modifier = Modifier.fillMaxWidth(), enabled = !loadingMore) {
                            if (loadingMore) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (loadingMore) "Loading…" else "Load more trailers")
                        }
                    }
                }
                if (error != null) {
                    item(key = "trailer-load-error") {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
