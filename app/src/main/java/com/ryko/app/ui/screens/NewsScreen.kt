package com.ryko.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.paging.LoadState
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ryko.app.data.news.NewsArticleEntity
import com.ryko.app.data.news.RykoNewsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NewsScreen() {
    val context = LocalContext.current
    val repository = remember(context) { RykoNewsRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val bookmarks by repository.observeBookmarks().collectAsState(initial = emptyList())
    val listState = rememberLazyListState()
    // Keep scraped thumbnails in screen state instead of updating Room for every image.
    // Room invalidates PagingSource on row updates, which can shift the reader's scroll.
    val resolvedImages = remember { mutableStateMapOf<String, String>() }
    val pullState = rememberPullToRefreshState()

    var category by remember { mutableStateOf("For You") }
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var savedOnly by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var initialLoading by remember { mutableStateOf(true) }
    var nextProviderIndex by remember { mutableIntStateOf(2) }
    var loadingAdditionalFeeds by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Checking publisher feeds…") }
    var legalArticle by remember { mutableStateOf<NewsArticleEntity?>(null) }
    var reportArticle by remember { mutableStateOf<NewsArticleEntity?>(null) }

    LaunchedEffect(query) {
        delay(250)
        debouncedQuery = query.trim()
    }

    val selectedCategory = if (category == "For You") "" else category
    val pagingFlow = remember(repository, selectedCategory, debouncedQuery, savedOnly, scope) {
        val source = if (savedOnly) {
            repository.pagedBookmarkedArticles(selectedCategory, debouncedQuery)
        } else {
            repository.pagedArticles(selectedCategory, debouncedQuery)
        }
        source.cachedIn(scope)
    }
    val pagedArticles = pagingFlow.collectAsLazyPagingItems()

    LaunchedEffect(category, debouncedQuery, savedOnly) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(repository) {
        repository.migrateLegacyBookmarks()
        try {
            val report = repository.refreshPriority(force = false)
            status = when {
                report.failed > 0 -> "Some priority feeds could not be refreshed. Cached stories are kept."
                else -> "Latest publisher feeds checked."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "Showing saved news. Refresh when you're online."
        } finally {
            initialLoading = false
        }
    }

    val categories = listOf("For You", "Anime", "Manga", "Manhwa", "Industry", "Movies", "Games")

    fun refreshNews() {
        if (refreshing) return
        scope.launch {
            refreshing = true
            status = "Refreshing news publishers…"
            try {
                val report = repository.refreshPriority(force = true)
                nextProviderIndex = 2
                pagedArticles.refresh()
                status = when {
                    report.failed == report.checked && report.checked > 0 -> "Refresh failed. Your cached stories are safe."
                    report.failed > 0 -> "News refreshed with some publisher errors."
                    else -> "News updated just now."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = "Refresh failed. Your cached stories are safe."
            } finally {
                refreshing = false
                initialLoading = false
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { refreshNews() },
        modifier = Modifier.fillMaxSize(),
        state = pullState,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "news-header") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("News", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                        Text("Anime & Manga Updates", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { savedOnly = !savedOnly }) {
                            Icon(
                                if (savedOnly) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = "Saved articles"
                            )
                        }
                        IconButton(onClick = { refreshNews() }, enabled = !refreshing) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh news")
                        }
                    }
                }
            }

            item(key = "news-search") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(horizontal = 15.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text("Search anime and manga news…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
                            )
                        }
                    }
                }
            }

            item(key = "news-categories") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { name ->
                        FilterChip(
                            selected = category == name,
                            onClick = { category = name; savedOnly = false },
                            label = { Text(name) }
                        )
                    }
                }
            }

            if (initialLoading && pagedArticles.itemCount == 0) {
                item(key = "news-skeleton-heading") {
                    Text("Latest News", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                items(4, key = { "news-skeleton-$it" }) {
                    NewsArticleSkeleton()
                }
                item(key = "news-initial-loading") {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LoadingIndicator(modifier = Modifier.size(42.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Loading publisher stories…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                item(key = "news-list-heading") {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(if (savedOnly) "Saved Articles" else "Latest News", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                if (savedOnly) "${pagedArticles.itemCount} saved stories loaded" else "${pagedArticles.itemCount} stories loaded",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (loadingAdditionalFeeds) {
                            LoadingIndicator(modifier = Modifier.size(30.dp))
                        }
                    }
                }

                if (pagedArticles.itemCount == 0 && pagedArticles.loadState.refresh !is LoadState.Loading) {
                    item(key = "news-empty") {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    if (savedOnly) Icons.Filled.BookmarkBorder else Icons.Filled.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(34.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    if (savedOnly) "No saved stories yet" else "No stories found",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    if (savedOnly) "Bookmark articles to keep them here." else status,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (!savedOnly) {
                                    OutlinedButton(onClick = { refreshNews() }) { Text("Try again") }
                                }
                            }
                        }
                    }
                } else {
                    items(
                        count = pagedArticles.itemCount,
                        key = pagedArticles.itemKey { it.url },
                        contentType = pagedArticles.itemContentType { "news-article" }
                    ) { index ->
                        val article = pagedArticles[index]
                        if (article == null) {
                            NewsArticleSkeleton()
                        } else {
                            RykoNewsArticleCard(
                                article = article,
                                saved = article.url in bookmarks,
                                onOpen = { openRykoArticle(context, article.url) },
                                onSave = {
                                    scope.launch { repository.setBookmarked(article.url, article.url !in bookmarks) }
                                },
                                onLegal = { legalArticle = article },
                                resolvedImageUrl = resolvedImages[article.url],
                                resolveImage = article.imageUrl.isNullOrBlank() && resolvedImages[article.url].isNullOrBlank(),
                                onResolveImage = { item, failedUrl ->
                                    scope.launch {
                                        repository.resolveArticleImage(item, failedUrl)?.let { imageUrl ->
                                            resolvedImages[item.url] = imageUrl
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                when (val appendState = pagedArticles.loadState.append) {
                    is LoadState.Loading -> item(key = "news-page-loading") {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LoadingIndicator(modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Loading more stories…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    is LoadState.Error -> item(key = "news-page-error") {
                        OutlinedButton(onClick = { pagedArticles.retry() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Retry loading stories")
                        }
                    }
                    else -> Unit
                }

                if (!savedOnly && nextProviderIndex < repository.providers.size && !loadingAdditionalFeeds) {
                    item(key = "news-load-next-source") {
                        OutlinedButton(
                            onClick = {
                                if (!loadingAdditionalFeeds && nextProviderIndex < repository.providers.size) {
                                    scope.launch {
                                        loadingAdditionalFeeds = true
                                        val index = nextProviderIndex
                                        try {
                                            val report = repository.refreshProviderAt(index, force = false)
                                            if (report.failed == 0) {
                                                nextProviderIndex = (index + 1).coerceAtMost(repository.providers.size)
                                            }
                                            pagedArticles.refresh()
                                            status = when {
                                                report.failed > 0 -> "That publisher could not be refreshed. Try again later."
                                                report.updated > 0 -> "Loaded stories from ${repository.providers[index].name}."
                                                else -> "Checked ${repository.providers[index].name}. No new stories were found."
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            status = "Couldn't load the next publisher."
                                        } finally {
                                            loadingAdditionalFeeds = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load next source · ${repository.providers.size - nextProviderIndex} left")
                        }
                    }
                }

                if (loadingAdditionalFeeds) {
                    item(key = "news-more-skeleton") { NewsArticleSkeleton() }
                }
            }

            item(key = "news-trending") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Trending", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Trending will be ranked using verified article activity and recency in a later update.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            item(key = "news-status") {
                Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "Sources: Anime News Network · Crunchyroll · Anime Corner · MyAnimeList · Manga Mogura",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    legalArticle?.let { article ->
        RykoNewsLegalSheet(
            article = article,
            onDismiss = { legalArticle = null },
            onReport = {
                legalArticle = null
                reportArticle = article
            }
        )
    }
    reportArticle?.let { article ->
        RykoNewsReportDialog(
            article = article,
            onDismiss = { reportArticle = null },
            onSend = { reason, details ->
                openRykoReportEmail(context, article, reason, details)
                reportArticle = null
            }
        )
    }
}

@Composable
private fun RykoNewsArticleCard(
    article: NewsArticleEntity,
    saved: Boolean,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onLegal: () -> Unit,
    resolvedImageUrl: String?,
    resolveImage: Boolean,
    onResolveImage: (NewsArticleEntity, String?) -> Unit
) {
    val context = LocalContext.current
    val displayImageUrl = resolvedImageUrl ?: article.imageUrl
    LaunchedEffect(article.url, article.imageUrl, resolveImage) {
        if (resolveImage && article.imageUrl.isNullOrBlank()) onResolveImage(article, null)
    }
    var imageFailed by remember(article.url, displayImageUrl) { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().height(210.dp).background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer
                        )
                    )
                ),
                contentAlignment = Alignment.Center
            ) {
                if (!displayImageUrl.isNullOrBlank() && !imageFailed) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(displayImageUrl)
                            .size(720, 420)
                            // Several publisher CDNs reject hotlinked images unless the
                            // request identifies the publisher article as its referrer.
                            .httpHeaders(
                                NetworkHeaders.Builder()
                                    .set(
                                        "Referer",
                                        article.url
                                    )
                                    .set(
                                        "User-Agent",
                                        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                                    )
                                    .set("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                                    .build()
                            )
                            .crossfade(false)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .build(),
                        contentDescription = "Article image from ${article.source}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        onError = {
                            imageFailed = true
                            onResolveImage(article, displayImageUrl)
                        }
                    )
                }
                if (displayImageUrl.isNullOrBlank() || imageFailed) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(38.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        )
                        Text(
                            article.source,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                ) {
                    IconButton(
                        onClick = onLegal,
                        modifier = Modifier.size(42.dp).semantics {
                            contentDescription = "Content and legal information"
                        }
                    ) {
                        Text("!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        article.category.uppercase(Locale.getDefault()),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        article.source,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    article.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (article.summary.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "PUBLISHER-PROVIDED EXCERPT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            article.summary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        formatNewsDate(article.publishedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onSave) {
                            Icon(
                                if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = if (saved) "Remove bookmark" else "Bookmark article"
                            )
                        }
                        TextButton(onClick = onOpen) {
                            Text("Read article")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsArticleSkeleton() {
    val transition = rememberInfiniteTransition(label = "news-skeleton")
    val shimmer by transition.animateFloat(
        initialValue = 0.12f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(tween(950), repeatMode = RepeatMode.Reverse),
        label = "news-skeleton-alpha"
    )
    val base = MaterialTheme.colorScheme.onSurface.copy(alpha = shimmer)
    val brush = Brush.linearGradient(
        listOf(
            MaterialTheme.colorScheme.surfaceVariant,
            base,
            MaterialTheme.colorScheme.surfaceVariant
        )
    )
    Card(
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().height(172.dp).background(brush, RoundedCornerShape(18.dp)))
            Box(Modifier.fillMaxWidth(0.32f).height(10.dp).background(brush, RoundedCornerShape(20.dp)))
            Box(Modifier.fillMaxWidth(0.92f).height(17.dp).background(brush, RoundedCornerShape(20.dp)))
            Box(Modifier.fillMaxWidth(0.72f).height(17.dp).background(brush, RoundedCornerShape(20.dp)))
            Box(Modifier.fillMaxWidth().height(11.dp).background(brush, RoundedCornerShape(20.dp)))
            Box(Modifier.fillMaxWidth(0.65f).height(11.dp).background(brush, RoundedCornerShape(20.dp)))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RykoNewsLegalSheet(
    article: NewsArticleEntity,
    onDismiss: () -> Unit,
    onReport: () -> Unit
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Story information", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Source details, content handling and reporting",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "IMPORTANT — PLEASE READ",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            "A publisher feed makes a story discoverable; it does not grant Ryko permission to reuse its images or article content. Credit and a source link do not replace permission. Ryko has not yet recorded a provider-specific reuse-permission review for this feed.",
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp, letterSpacing = 0.1.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }
                Text(article.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                LegalInfoSection(
                    title = "STORY DETAILS",
                    body = "Publisher: ${article.source}\nCategory: ${article.category}\nPublication date: ${article.publishedLabel.ifBlank { formatNewsDate(article.publishedAt) }}"
                )
                Text(
                    "Feed address: ${article.feedUrl}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LegalInfoSection(
                    title = "CONTENT CRITERIA",
                    body = "This story was discovered through the publisher feed configured in Ryko. The headline and source details are taken from that feed. Any excerpt shown on the card is publisher-provided and is not represented as an independently written Ryko summary."
                )
                LegalInfoSection(
                    title = "COPYRIGHT & REUSE",
                    body = "Third-party articles, images, logos and other creative materials remain the property of their respective owners. Attribution and a source link do not by themselves grant permission to reproduce copyrighted material."
                )
                LegalInfoSection(
                    title = "RELEVANT INDIAN LAW",
                    body = "The Copyright Act, 1957, including Section 52, contains limited exceptions such as fair dealing for reporting current events. Whether an exception applies depends on the actual use and circumstances; it is not blanket permission to republish feed content. The Information Technology (Intermediary Guidelines and Digital Media Ethics Code) Rules, 2021 define a news aggregator by its role in determining, aggregating, curating and presenting news. Whether particular obligations apply to Ryko depends on how the service operates. This is general information, not legal advice."
                )
                LegalInfoSection(
                    title = "DATA & REPORT PRIVACY",
                    body = "Saved-story bookmarks are stored locally in Ryko's database. If you choose to report a story, Ryko opens your email app with a prefilled message; no report is sent automatically by Ryko. You must review and send it. Your email app and email provider handle the message under their own privacy practices. Loading publisher feeds also makes network requests to those providers."
                )
                LegalInfoSection(
                    title = "CREDIT & ORIGINAL REPORTING",
                    body = "Originally published by ${article.source}. Open the original publisher page for the complete article, context, corrections and updates."
                )
                OutlinedButton(onClick = { openRykoArticle(context, article.url) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open original article")
                }
                Text(
                    "This notice describes Ryko's content-handling approach. It is not legal advice or a declaration that every item has been legally approved.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider()
            Button(
                onClick = onReport,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)
            ) {
                Icon(Icons.Filled.Flag, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Report a concern")
            }
        }
    }
}

@Composable
private fun LegalInfoSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RykoNewsReportDialog(
    article: NewsArticleEntity,
    onDismiss: () -> Unit,
    onSend: (String, String) -> Unit
) {
    val reasons = listOf(
        "Copyright or permission concern",
        "Missing or incorrect credit",
        "Incorrect or outdated information",
        "Image or artwork concern",
        "Other"
    )
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    var details by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report this story") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose the reason for your report.")
                reasons.forEach { reason ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedReason == reason, onClick = { selectedReason = reason })
                        Text(reason, modifier = Modifier.clickable { selectedReason = reason })
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Additional details (optional)") },
                    minLines = 2,
                    maxLines = 4
                )
                Text(
                    "Your email app will open with the report addressed to rykocollection@gmail.com. You must review and send it yourself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSend(selectedReason, details) },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Continue to email") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun formatNewsDate(timestamp: Long): String {
    return runCatching {
        SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()).format(Date(timestamp))
    }.getOrDefault("Recently")
}

private fun openRykoArticle(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

private fun openRykoReportEmail(
    context: Context,
    article: NewsArticleEntity,
    reason: String,
    details: String
) {
    val subject = Uri.encode("Ryko News report: ${article.title}")
    val body = Uri.encode(
        "Hello Ryko team,\n\nI would like to report a concern about this news story.\n\n" +
            "Reason: $reason\n" +
            "Title: ${article.title}\n" +
            "Publisher: ${article.source}\n" +
            "Article URL: ${article.url}\n\n" +
            "Additional details: ${details.ifBlank { "Not provided" }}\n\nThank you."
    )
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:rykocollection@gmail.com?subject=$subject&body=$body"))
    runCatching { context.startActivity(Intent.createChooser(intent, "Send report")) }
}