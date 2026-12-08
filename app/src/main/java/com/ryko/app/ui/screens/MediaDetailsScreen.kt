package com.ryko.app.ui.screens

import com.anisync.android.presentation.details.MediaStatsState
import com.anisync.android.presentation.details.MediaDetailsViewModel as AniSyncMediaDetailsViewModel
import com.anisync.android.presentation.details.DetailsUiState as AniSyncDetailsUiState
import com.anisync.android.presentation.details.components.mediaStatsTabContent
import com.anisync.android.domain.MediaStats as AniSyncMediaStats
import com.anisync.android.domain.MediaRanking as AniSyncMediaRanking
import com.anisync.android.domain.MediaRankingType as AniSyncMediaRankingType
import com.anisync.android.domain.MediaTrendPoint as AniSyncMediaTrendPoint
import com.anisync.android.domain.MediaAiringTrend as AniSyncMediaAiringTrend
import com.anisync.android.domain.MediaScoreSlice as AniSyncMediaScoreSlice
import com.anisync.android.domain.MediaStatusSlice as AniSyncMediaStatusSlice

import android.content.Intent
import android.net.Uri
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.viewinterop.AndroidView
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.CookieManager

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import coil3.compose.AsyncImage
import com.ryko.app.ui.components.RykoMediaPoster
import com.ryko.app.ui.RykoSocialSessionViewModel
import com.anisync.android.presentation.review.ReviewHandoffs
import androidx.compose.ui.layout.ContentScale
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniListAccountApi
import com.ryko.app.data.anilist.AniListTokenStore
import com.ryko.app.data.anilist.AniListSyncRepository
import com.ryko.app.data.news.RykoNewsDatabase
import com.ryko.app.data.news.AniListAccountEntryEntity
import android.widget.Toast
import com.ryko.app.data.anilist.AniMedia
import com.ryko.app.data.anilist.MangaTypeClassifier
import com.ryko.app.data.anilist.MangaType
import com.ryko.app.data.anilist.MangaTypeClassification
import com.ryko.app.data.anilist.MangaClassificationStatus
import com.ryko.app.data.anilist.AniCharacter
import com.ryko.app.data.anilist.AniRelation
import com.ryko.app.ui.components.RykoConnectedButtonGroup
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun MediaDetailsScreen(
    title: String,
    mediaType: String,
    onBack: () -> Unit,
    onCharacterClick: (String) -> Unit,
    mediaId: Int,
    onMediaClick: (String, String) -> Unit,
    onAniListConnect: () -> Unit = {},
    onUserClick: (String) -> Unit = {},
    onForumMediaClick: (Int, String) -> Unit = { _, _ -> },
    onForumThreadClick: (Int) -> Unit = {},
    onReviewClick: (Int, String) -> Unit = { _, _ -> },
    onWriteReviewClick: (Int, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val accountDao = remember(context) { RykoNewsDatabase.get(context.applicationContext).newsDao() }
    val accountEntries by accountDao.observeAniListAccountEntries().collectAsState(initial = emptyList())
    val availableCustomLists = remember(accountEntries) {
        accountEntries.filterNot { it.isPrivate }.flatMap { entry ->
            runCatching {
                val json = org.json.JSONArray(entry.customListsJson)
                (0 until json.length()).map { json.optString(it).trim() }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
    }
    val mangaTypeClassifier = remember(context) { MangaTypeClassifier(context.applicationContext) }
    val libraryScope = rememberCoroutineScope()
    var isSaved by remember { mutableStateOf(false) }
    var isFavourite by remember { mutableStateOf(false) }
    var libraryStatus by remember { mutableStateOf("Planning") }
    var statusMenuExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val isAnime = mediaType.equals("anime", ignoreCase = true)
    val typeLabel = if (isAnime) "ANIME" else "MANGA"
    var media by remember { mutableStateOf<AniMedia?>(null) }
    var mangaTypeClassification by remember { mutableStateOf<MangaTypeClassification?>(null) }
    var characters by remember { mutableStateOf<List<AniCharacter>>(emptyList()) }
    var relations by remember { mutableStateOf<List<AniRelation>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var mediaStatsState by remember(mediaId) { mutableStateOf(MediaStatsState()) }
    val aniSyncDetailsViewModel: AniSyncMediaDetailsViewModel = hiltViewModel()
    val socialSessionViewModel: RykoSocialSessionViewModel = hiltViewModel()
    val aniSyncDetailsState by aniSyncDetailsViewModel.uiState.collectAsStateWithLifecycle()
    val socialFollowing by aniSyncDetailsViewModel.following.collectAsStateWithLifecycle()
    val socialHasMoreFollowing by aniSyncDetailsViewModel.hasMoreFollowing.collectAsStateWithLifecycle()
    val socialDiscussions by aniSyncDetailsViewModel.discussions.collectAsStateWithLifecycle()
    val socialDiscussionsLoad by aniSyncDetailsViewModel.discussionsLoad.collectAsStateWithLifecycle()
    val socialSessionReady by socialSessionViewModel.sessionReady.collectAsStateWithLifecycle()
    val aniSyncMediaDetails = (aniSyncDetailsState as? AniSyncDetailsUiState.Success)?.details
    LaunchedEffect(mediaId) { socialSessionViewModel.syncFromRyko() }
    LaunchedEffect(mediaId, selectedTab, socialSessionReady) {
        if (selectedTab == 3 && socialSessionReady) aniSyncDetailsViewModel.ensureSocialLoaded()
    }
    var statsRefreshKey by remember(mediaId) { mutableIntStateOf(0) }
    var lastClassificationRefreshKey by remember { mutableIntStateOf(0) }
    var countdownText by remember { mutableStateOf<String?>(null) }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var libraryBusy by remember { mutableStateOf(false) }
    var editingLibraryEntry by remember { mutableStateOf<AniListAccountEntryEntity?>(null) }
    LaunchedEffect(mediaId, selectedTab, statsRefreshKey) {
        if (selectedTab != 2 || mediaId <= 0) return@LaunchedEffect
        mediaStatsState = mediaStatsState.copy(isLoading = true, isError = false)
        try {
            val source = AniListClient.mediaStats(mediaId, forceRefresh = statsRefreshKey > 0)
            val mapped = AniSyncMediaStats(
                rankings = source.rankings.map { ranking ->
                    AniSyncMediaRanking(
                        rank = ranking.rank,
                        type = if (ranking.type.equals("POPULAR", ignoreCase = true))
                            AniSyncMediaRankingType.POPULAR else AniSyncMediaRankingType.RATED,
                        year = ranking.year,
                        season = ranking.season,
                        allTime = ranking.allTime,
                        context = ranking.context
                    )
                },
                recentActivity = source.recentActivity.map {
                    AniSyncMediaTrendPoint(dateSeconds = it.date, activity = it.trending)
                },
                airingProgression = source.airingProgression.map {
                    AniSyncMediaAiringTrend(
                        episode = it.episode,
                        dateSeconds = it.date,
                        averageScore = it.averageScore,
                        watching = it.inProgress
                    )
                },
                scoreDistribution = source.scoreDistribution.map {
                    AniSyncMediaScoreSlice(score = it.score, amount = it.amount)
                },
                statusDistribution = source.statusDistribution.map {
                    AniSyncMediaStatusSlice(status = it.status, amount = it.amount)
                }
            )
            mediaStatsState = MediaStatsState(
                stats = mapped,
                isLoading = false,
                isError = false,
                initialized = true
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mediaStatsState = mediaStatsState.copy(isLoading = false, isError = true)
        }
    }

    LaunchedEffect(media?.airingAt) {
        val airingAt = media?.airingAt ?: return@LaunchedEffect
        while (true) {
            val remaining = airingAt - System.currentTimeMillis() / 1000L
            if (remaining <= 0L) {
                countdownText = "Episode released"
                break
            }
            val days = remaining / 86400
            val hours = (remaining % 86400) / 3600
            val minutes = (remaining % 3600) / 60
            val seconds = remaining % 60
            countdownText = if (days > 0) "%dd %02d:%02d:%02d".format(days, hours, minutes, seconds)
                else "%02d:%02d:%02d".format(hours, minutes, seconds)
            delay(1000)
        }
    }
    LaunchedEffect(mediaId) {
        val token = AniListTokenStore.read(context)
        if (!token.isNullOrBlank()) {
            runCatching {
                val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()
                val viewer = AniListAccountApi.viewer(token)
                var entry = dao.getAniListAccountEntry(mediaId, typeLabel)
                if (entry == null) {
                    val remoteId = AniListAccountApi.findListEntryId(token, viewer.id, mediaId)
                    if (remoteId != null) {
                        AniListSyncRepository(context).sync(token, viewer.id)
                        entry = dao.getAniListAccountEntry(mediaId, typeLabel)
                    }
                }
                isSaved = entry != null
                libraryStatus = entry?.status ?: "PLANNING"
                isFavourite = AniListAccountApi.isFavourite(token, mediaId)
            }.onFailure {
                Toast.makeText(context, it.message ?: "Could not load AniList list state.", Toast.LENGTH_LONG).show()
            }
        } else {
            isSaved = false
            isFavourite = false
            libraryStatus = "PLANNING"
        }
    }
    fun toggleSaved() {
        if (libraryBusy) return
        libraryScope.launch {
            val token = AniListTokenStore.read(context)
            if (token.isNullOrBlank()) {
                Toast.makeText(context, "Connect your AniList account to use your library.", Toast.LENGTH_LONG).show()
                onAniListConnect()
                return@launch
            }
            libraryBusy = true
            runCatching {
                val repository = AniListSyncRepository(context)
                if (isSaved) repository.deleteEntry(token, mediaId, typeLabel)
                else repository.addEntry(token, mediaId)
            }.onSuccess {
                isSaved = !isSaved
                if (!isSaved) libraryStatus = "PLANNING"
            }.onFailure {
                Toast.makeText(context, it.message ?: "AniList library update failed.", Toast.LENGTH_LONG).show()
            }
            libraryBusy = false
        }
    }
    fun openLibraryEditor() {
        if (libraryBusy) return
        libraryScope.launch {
            val token = AniListTokenStore.read(context)
            if (token.isNullOrBlank()) {
                Toast.makeText(context, "Connect your AniList account to use your library.", Toast.LENGTH_LONG).show()
                onAniListConnect()
                return@launch
            }
            libraryBusy = true
            runCatching {
                val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()
                val existing = dao.getAniListAccountEntry(mediaId, typeLabel)
                if (existing != null) existing else {
                    val viewer = AniListAccountApi.viewer(token)
                    val remoteId = AniListAccountApi.findListEntryId(token, viewer.id, mediaId)
                    if (remoteId != null) {
                        AniListSyncRepository(context).sync(token, viewer.id)
                        dao.getAniListAccountEntry(mediaId, typeLabel)
                    } else null
                } ?: AniListAccountEntryEntity(
                    mediaId = mediaId,
                    mediaType = typeLabel,
                    entryId = 0,
                    title = media?.title?.ifBlank { title } ?: title,
                    cover = media?.cover.orEmpty(),
                    status = "PLANNING",
                    score = 0.0,
                    progress = 0,
                    progressVolumes = 0,
                    repeat = 0,
                    priority = 0,
                    notes = "",
                    isPrivate = false,
                    hiddenFromStatusLists = false,
                    customListsJson = "[]",
                    syncedAt = 0L
                )
            }.onSuccess { editingLibraryEntry = it }
                .onFailure { Toast.makeText(context, it.message ?: "Could not open AniList editor.", Toast.LENGTH_LONG).show() }
            libraryBusy = false
        }
    }

    fun toggleFavourite() {
        if (libraryBusy) return
        libraryScope.launch {
            val token = AniListTokenStore.read(context)
            if (token.isNullOrBlank()) {
                Toast.makeText(context, "Connect your AniList account to manage favourites.", Toast.LENGTH_LONG).show()
                onAniListConnect()
                return@launch
            }
            libraryBusy = true
            runCatching { AniListAccountApi.toggleFavourite(token, typeLabel, mediaId) }
                .onSuccess { isFavourite = it }
                .onFailure { Toast.makeText(context, it.message ?: "Favourite update failed.", Toast.LENGTH_LONG).show() }
            libraryBusy = false
        }
    }
    fun updateLibraryStatus(status: String) {
        if (libraryBusy) return
        libraryScope.launch {
            val token = AniListTokenStore.read(context)
            if (token.isNullOrBlank()) { onAniListConnect(); return@launch }
            libraryBusy = true
            runCatching {
                val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()
                val entry = dao.getAniListAccountEntry(mediaId, typeLabel)
                    ?: throw IllegalStateException("Sync your AniList library before editing this entry.")
                val custom = org.json.JSONArray(entry.customListsJson)
                AniListSyncRepository(context).saveEntry(
                    token, entry, status, entry.score, entry.progress, entry.progressVolumes,
                    entry.repeat, entry.priority, entry.isPrivate, entry.notes,
                    entry.hiddenFromStatusLists, (0 until custom.length()).map { custom.optString(it) }
                )
            }.onSuccess { libraryStatus = status }
                .onFailure { Toast.makeText(context, it.message ?: "Could not update AniList status.", Toast.LENGTH_LONG).show() }
            libraryBusy = false
        }
    }

    LaunchedEffect(media?.id, refreshKey) {
        val forceClassificationRefresh = refreshKey != lastClassificationRefreshKey
        lastClassificationRefreshKey = refreshKey
        val currentMedia = media
        if (isAnime || currentMedia == null) {
            mangaTypeClassification = null
        } else {
            mangaTypeClassification = null
            mangaTypeClassification = try {
                mangaTypeClassifier.classify(currentMedia, forceRefresh = forceClassificationRefresh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                MangaTypeClassification(
                    type = MangaType.UNKNOWN,
                    confidence = 0f,
                    source = "Catalogue verification",
                    evidence = "Type lookup could not be completed",
                    checkedAt = System.currentTimeMillis()
                )
            }
        }
    }

    LaunchedEffect(mediaId, refreshKey) {
        loading = true
        loadError = null
        try {
            if (mediaId <= 0) throw IllegalArgumentException("Invalid AniList title ID.")
            val result = AniListClient.media(mediaId, forceRefresh = refreshKey > 0)
            media = result.first
            characters = result.second.first
            relations = result.second.second
            if (media == null) loadError = "This title could not be found on AniList."
        } catch (e: Exception) { loadError = e.message ?: "Unable to load title." }
        finally { loading = false }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Box {
                Box(
                    modifier = Modifier.fillMaxWidth().height(250.dp).background(
                        Brush.linearGradient(listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.surface,
                        )),
                    ),
                ) {
                    if (!media?.banner.isNullOrBlank()) {
                        AsyncImage(media?.banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.88f))
                    )))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                    Row {
                        IconButton(onClick = { refreshKey++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh title information") }
                        AnimatedActionIcon(
                            active = isFavourite,
                            inactiveIcon = Icons.Outlined.FavoriteBorder,
                            activeIcon = Icons.Filled.Favorite,
                            activeTint = MaterialTheme.colorScheme.primary,
                            description = if (isFavourite) "Remove favourite" else "Add favourite",
                            onClick = { toggleFavourite() },
                        )
                        AnimatedActionIcon(
                            active = isSaved,
                            inactiveIcon = Icons.Outlined.BookmarkBorder,
                            activeIcon = Icons.Filled.Bookmark,
                            activeTint = MaterialTheme.colorScheme.primary,
                            description = if (isSaved) "Remove from library" else "Save to library",
                            onClick = { if (isSaved) toggleSaved() else openLibraryEditor() },
                        )
                    }
                }
                Row(
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Surface(
                        modifier = Modifier.size(width = 108.dp, height = 152.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        tonalElevation = 4.dp,
                    ) {
                        if (!media?.cover.isNullOrBlank()) {
                            RykoMediaPoster(media?.cover, media?.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text("RYKO", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        if (isAnime) {
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(50)) {
                                Text("ANIME", modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        } else if (media != null) {
                            val classification = mangaTypeClassification
                            val badgeText = when {
                                classification == null -> "CHECKING TYPE"
                                classification.status == MangaClassificationStatus.REVIEW -> "TYPE REVIEW"
                                classification.status == MangaClassificationStatus.UNAVAILABLE -> "TYPE CHECK LATER"
                                classification.isKnown -> classification.type.name
                                else -> "MANGA · TYPE UNVERIFIED"
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    badgeText,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(media?.title ?: title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (isAnime) {
                            Text(media?.format?.takeIf { it.isNotBlank() } ?: "Loading catalogue information…",
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetaPill("Score ${media?.score ?: "—"}")
                    MetaPill("Status ${media?.status ?: "—"}")
                    MetaPill(if (isAnime) "Episodes ${media?.episodes ?: "—"}" else "Chapters ${media?.chapters ?: "—"}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { openLibraryEditor() }, enabled = !libraryBusy, modifier = Modifier.weight(1f)) {
                        AnimatedContent(targetState = isSaved, transitionSpec = {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                        }, label = "library-button-content") { saved ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(if (saved) "Edit Library Entry" else "Add to Library")
                            }
                        }
                    }
                    OutlinedButton(onClick = { toggleFavourite() }) {
                        Icon(if (isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Toggle favourite", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        if (isSaved) {
            item {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    TextButton(onClick = { statusMenuExpanded = true }) {
                        Text("Library status: " + libraryStatus.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() })
                        Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = statusMenuExpanded, onDismissRequest = { statusMenuExpanded = false }) {
                        listOf("CURRENT", "COMPLETED", "PLANNING", "PAUSED", "DROPPED", "REPEATING").forEach { status ->
                            DropdownMenuItem(text = { Text(status) }, onClick = {
                                updateLibraryStatus(status)
                                statusMenuExpanded = false
                            })
                        }
                    }
                }
            }
        }
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isAnime && media?.airingAt != null && countdownText != null) {
                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Next episode • Episode ${media?.airingEpisode ?: "—"}", fontWeight = FontWeight.SemiBold)
                                Text(countdownText ?: "", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Text("External links", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val entryTitle = media?.title?.takeIf { it.isNotBlank() } ?: title
                val listedLinks = media?.externalLinks.orEmpty().filter { link ->
                    if (isAnime) link.type.equals("STREAMING", ignoreCase = true)
                    else !link.type.equals("SOCIAL", ignoreCase = true) &&
                        !link.type.equals("VIDEO", ignoreCase = true)
                }
                val googleUrl = "https://www.google.com/search?q=" + URLEncoder.encode(entryTitle, "UTF-8")
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(listedLinks) { link ->
                        ProviderSearchCard(
                            name = link.site,
                            url = link.url,
                            modifier = Modifier.width(154.dp)
                        )
                    }
                    item {
                        ProviderSearchCard(
                            name = "Google",
                            url = googleUrl,
                            modifier = Modifier.width(154.dp)
                        )
                    }
                }
            }
        }
        item {
            val sectionOptions = listOf("Overview", if (isAnime) "Characters" else "Creators", "Stats", "Social")
            RykoConnectedButtonGroup(
                options = sectionOptions,
                selected = sectionOptions[selectedTab],
                onSelect = { label -> selectedTab = sectionOptions.indexOf(label) },
                modifier = Modifier.padding(horizontal = 16.dp),
                icons = listOf(
                    androidx.compose.material.icons.Icons.Filled.Info,
                    androidx.compose.material.icons.Icons.Filled.Group,
                    androidx.compose.material.icons.Icons.Filled.BarChart,
                    androidx.compose.material.icons.Icons.Filled.Forum,
                ),
            )
        }
        if (selectedTab == 2) {
            mediaStatsTabContent(
                state = mediaStatsState,
                meanScore = media?.score?.toIntOrNull(),
                isManga = !isAnime,
                onRetry = { statsRefreshKey++ }
            )
        } else if (selectedTab == 3) {
            item {
                AniSyncMediaSocialTab(
                    mediaId = mediaId,
                    details = aniSyncMediaDetails,
                    following = socialFollowing,
                    hasMoreFollowing = socialHasMoreFollowing,
                    discussions = socialDiscussions,
                    discussionsLoad = socialDiscussionsLoad,
                    onRetryDiscussions = { aniSyncDetailsViewModel.retryDiscussions() },
                    onDiscussionClick = { thread -> onForumThreadClick(thread.id) },
                    onViewAllDiscussions = { onForumMediaClick(mediaId, media?.title ?: title) },
                    onStartDiscussion = { onForumMediaClick(mediaId, media?.title ?: title) },
                    onWriteReview = { onWriteReviewClick(mediaId, media?.title ?: title) },
                    onReviewClick = { review ->
                        ReviewHandoffs.offer(review)
                        onReviewClick(review.id, mediaType)
                    },
                    onUserClick = onUserClick,
                )
            }
        } else {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (selectedTab) {
                        0 -> {
                            ExpandableInfoCard(
                                title = "Synopsis",
                                text = media?.description?.replace(Regex("<[^>]*>"), "")
                                    ?.replace("&quot;", "\"")
                                    ?.replace("&amp;", "&")
                                    ?.replace("&lt;", "<")
                                    ?.replace("&gt;", ">")
                                    ?.trim()
                                    ?.takeIf { it.isNotBlank() }
                                    ?: if (loading) "Loading synopsis…" else "No synopsis available.",
                                expanded = synopsisExpanded,
                                onExpandedChange = { synopsisExpanded = it }
                            )
                            media?.let { GenreAnalyticsCard(it) }
                            DetailsInfoCard("Information", listOf(
                                "Format" to (media?.format ?: "—"),
                                "Release year" to (media?.year ?: "—"),
                                "Status" to (media?.status ?: "—"),
                                "Score" to (media?.score ?: "—"),
                            ))
                            if (isAnime && !media?.trailerUrl.isNullOrBlank()) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.extraLarge,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Trailer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        EmbeddedTrailerPlayer(media?.trailerUrl.orEmpty())
                                    }
                                }
                            }
                            if (relations.isNotEmpty()) {
                                Text("Related titles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                relations.forEach { relation ->
                                    Card(onClick = { onMediaClick(if (relation.type == "ANIME") "anime" else "manga", relation.id.toString()) },
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (relation.cover.isNotBlank()) AsyncImage(relation.cover, relation.title, Modifier.size(62.dp, 86.dp), contentScale = ContentScale.Crop)
                                            Column {
                                                Text(relation.title, fontWeight = FontWeight.Bold)
                                                Text(relation.relation, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            if (isAnime) {
                                Text("Characters", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                if (characters.isEmpty()) Text(if (loading) "Loading characters…" else "No character data available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                characters.forEach { character -> AniCharacterCard(character) { onCharacterClick(character.id.toString()) } }
                            } else {
                                DetailsInfoCard("Creators", listOf("Author / Artist" to "Creator credits are not available in this response."))
                            }
                        }
                    }
                }
            }
        }
    }
    editingLibraryEntry?.let { entry ->
        AniListEntryEditorDialog(
            entry = entry,
            availableCustomLists = availableCustomLists,
            onDismiss = { if (!libraryBusy) editingLibraryEntry = null },
            saving = libraryBusy,
            maxProgress = (if (entry.mediaType == "ANIME") media?.episodes else media?.chapters)
                ?.toIntOrNull()?.takeIf { it > 0 } ?: 0,
            onDelete = {
                libraryScope.launch {
                    val token = AniListTokenStore.read(context)
                    if (token.isNullOrBlank()) {
                        Toast.makeText(context, "Connect AniList again before deleting.", Toast.LENGTH_LONG).show()
                    } else {
                        libraryBusy = true
                        runCatching {
                            AniListSyncRepository(context).deleteEntry(token, entry.mediaId, entry.mediaType)
                        }.onSuccess {
                            isSaved = false
                            libraryStatus = "PLANNING"
                            editingLibraryEntry = null
                        }.onFailure {
                            Toast.makeText(context, it.message ?: "Could not delete AniList entry.", Toast.LENGTH_LONG).show()
                        }
                        libraryBusy = false
                    }
                }
            },
            onSave = { values ->
                libraryScope.launch {
                    val token = AniListTokenStore.read(context)
                    if (token.isNullOrBlank()) {
                        Toast.makeText(context, "Connect AniList again before saving.", Toast.LENGTH_LONG).show()
                    } else {
                        libraryBusy = true
                        runCatching {
                            AniListSyncRepository(context).saveEntry(
                                token, entry, values.status, values.score, values.progress,
                                values.progressVolumes, values.repeat, values.priority,
                                values.isPrivate, values.notes, values.hiddenFromStatusLists,
                                values.customLists
                            )
                        }.onSuccess {
                            isSaved = true
                            libraryStatus = values.status
                            editingLibraryEntry = null
                        }.onFailure {
                            Toast.makeText(context, it.message ?: "Could not save AniList entry.", Toast.LENGTH_LONG).show()
                        }
                        libraryBusy = false
                    }
                }
            }
        )
    }
}


@Composable
private fun AniCharacterCard(character: AniCharacter, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (character.image.isNotBlank()) AsyncImage(character.image, character.name, Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(character.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(character.role.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Text("Open character profile  ›", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SampleCharacterCard(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(76.dp).background(
                    Brush.linearGradient(listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.tertiaryContainer,
                    )),
                    RoundedCornerShape(18.dp),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Text("KR", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Kairo Ren", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Sample character • Main role", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Tap to open character page  ›", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun AnimatedActionIcon(
    active: Boolean,
    inactiveIcon: androidx.compose.ui.graphics.vector.ImageVector,
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector,
    activeTint: Color,
    description: String,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (active) 1.22f else 1f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "action-icon-scale",
    )
    val tint by animateColorAsState(
        targetValue = if (active) activeTint else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(220),
        label = "action-icon-tint",
    )
    IconButton(onClick = onClick) {
        AnimatedContent(targetState = active, transitionSpec = {
            (fadeIn(tween(140)) + scaleIn(tween(220))) togetherWith fadeOut(tween(100))
        }, label = "action-icon") { selected ->
            Icon(
                imageVector = if (selected) activeIcon else inactiveIcon,
                contentDescription = description,
                tint = tint,
                modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
            )
        }
    }
}

@Composable
private fun MetaPill(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(50)) {
        Text(text, modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun DetailsInfoCard(title: String, lines: List<Pair<String, String>>) {
    Card(modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            lines.forEach { (label, value) ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}


@Composable
private fun ProviderSearchCard(
    name: String,
    url: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val domain = Uri.parse(url).host.orEmpty()
    Card(
        onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            AsyncImage(
                model = "https://www.google.com/s2/favicons?domain=$domain&sz=64",
                contentDescription = "$name logo",
                modifier = Modifier.size(26.dp)
            )
            Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ExpandableInfoCard(
    title: String,
    text: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val canExpand = text.length > 320
    val displayedText = if (expanded || !canExpand) text else text.take(320).trimEnd() + "…"
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                displayedText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (canExpand) {
                androidx.compose.material3.TextButton(onClick = { onExpandedChange(!expanded) }) {
                    Text(if (expanded) "Show less" else "Read full synopsis")
                }
            }
        }
    }
}


@Composable
private fun EmbeddedTrailerPlayer(trailerUrl: String) {
    val uri = Uri.parse(trailerUrl)
    val host = uri.host.orEmpty().lowercase()
    val videoId = when {
        host.contains("youtube.com") -> uri.getQueryParameter("v")
            ?: uri.pathSegments.let { segments ->
                val index = segments.indexOfFirst { it == "embed" || it == "shorts" || it == "live" }
                if (index >= 0) segments.getOrNull(index + 1) else null
            }.orEmpty()
        host.contains("youtu.be") -> uri.lastPathSegment.orEmpty()
        host.contains("dailymotion.com") -> uri.lastPathSegment.orEmpty()
        else -> ""
    }

    if (host.contains("youtube") || host.contains("youtu.be")) {
        if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            Text("This YouTube trailer link is invalid.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        val lifecycleOwner = LocalLifecycleOwner.current
        var youtubePlayer by remember(videoId) { mutableStateOf<YouTubePlayer?>(null) }
        var youtubePlayerView by remember(videoId) { mutableStateOf<YouTubePlayerView?>(null) }
        LaunchedEffect(youtubePlayer, videoId) { youtubePlayer?.cueVideo(videoId, 0f) }
        DisposableEffect(lifecycleOwner, youtubePlayerView) {
            onDispose {
                youtubePlayer?.pause()
                youtubePlayerView?.let { lifecycleOwner.lifecycle.removeObserver(it) }
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large),
            factory = { viewContext ->
                YouTubePlayerView(viewContext).apply {
                    enableAutomaticInitialization = false
                    lifecycleOwner.lifecycle.addObserver(this)
                    val options = IFramePlayerOptions.Builder(viewContext)
                        .controls(1).fullscreen(0).autoplay(0).build()
                    initialize(object : AbstractYouTubePlayerListener() {
                        override fun onReady(player: YouTubePlayer) { youtubePlayer = player }
                    }, options)
                    youtubePlayerView = this
                }
            },
        )
        return
    }

    if (!host.contains("dailymotion.com") || videoId.isBlank()) {
        Text("This trailer format cannot be embedded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val playableUrl = "https://www.dailymotion.com/embed/video/$videoId"
    val html = """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
        <style>html,body{margin:0;padding:0;background:#000;width:100%;height:100%;overflow:hidden}
        iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style>
        </head><body>
        <iframe src="$playableUrl" title="Trailer"
          allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
          allowfullscreen></iframe>
        </body></html>
    """.trimIndent()
    AndroidView(
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large),
        factory = { viewContext ->
            WebView(viewContext).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = true
                settings.loadsImagesAutomatically = true
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.setSupportMultipleWindows(false)
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                setBackgroundColor(android.graphics.Color.BLACK)
                setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                tag = playableUrl
                loadDataWithBaseURL("https://www.dailymotion.com/", html, "text/html", "UTF-8", null)
            }
        },
        update = { webView ->
            if (webView.tag != playableUrl) {
                webView.tag = playableUrl
                webView.loadDataWithBaseURL("https://www.dailymotion.com/", html, "text/html", "UTF-8", null)
            }
        }
    )
}
