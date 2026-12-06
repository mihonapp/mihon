package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.network.NetworkHeaders
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniMedia

private enum class HomeMode { Anime, Manga }
private data class HomeSectionData(val title: String, val cards: List<AniMedia>)

@Composable
fun HomeScreen(onSearchClick: () -> Unit, onBrowseClick: (String) -> Unit, onMediaClick: (String, String) -> Unit) {
    var mode by rememberSaveable { mutableStateOf(HomeMode.Anime) }
    val animeState = rememberLazyListState()
    val mangaState = rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 18.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("RYKO", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary)
                Text("Anime & Manga", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onSearchClick) { Icon(Icons.Filled.Search, contentDescription = "Search") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            HomeMode.entries.forEach { item ->
                Surface(onClick = { mode = item }, modifier = Modifier.weight(1f).height(42.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = if (mode == item) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(item.name, fontWeight = if (mode == item) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
        if (mode == HomeMode.Anime) AniListHomeFeed("ANIME", animeState, onBrowseClick, onMediaClick)
        else AniListHomeFeed("MANGA", mangaState, onBrowseClick, onMediaClick)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AniListHomeFeed(type: String, listState: LazyListState, onBrowseClick: (String) -> Unit,
                            onMediaClick: (String, String) -> Unit) {
    var sections by remember(type) { mutableStateOf<List<HomeSectionData>>(emptyList()) }
    var loading by remember(type) { mutableStateOf(true) }
    var error by remember(type) { mutableStateOf<String?>(null) }
    var refresh by remember(type) { mutableIntStateOf(0) }
    var forceRefreshNext by remember(type) { mutableStateOf(false) }
    LaunchedEffect(type, refresh) {
        val shouldForceRefresh = forceRefreshNext
        forceRefreshNext = false
        loading = true
        error = null
        try {
            val trending = AniListClient.discover(type, "TRENDING_DESC", forceRefresh = shouldForceRefresh)
            val popular = AniListClient.discover(type, "POPULARITY_DESC", forceRefresh = refresh > 0)
            val updated = AniListClient.discover(type, "UPDATED_AT_DESC", forceRefresh = refresh > 0)
            sections = listOf(
                HomeSectionData(if (type == "ANIME") "Trending Anime" else "Trending Manga", trending),
                HomeSectionData(if (type == "ANIME") "Popular Anime" else "Popular Manga", popular),
                HomeSectionData("Recently Updated", updated)
            )
        } catch (e: Exception) { error = e.message ?: "Could not load AniList catalogue." }
        finally { loading = false }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Discover", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = { forceRefreshNext = true; refresh++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh catalogue") }
            }
        }
        item { HomeHeroCarousel(type, onBrowseClick, onMediaClick, refresh) }
        if (loading && sections.isEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
        }
        if (error != null && sections.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Catalogue unavailable", style = MaterialTheme.typography.titleMedium)
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { refresh++ }) { Text("Try again") }
            }
        }
        items(sections, key = { it.title }) { section ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(section.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { onBrowseClick(if (type == "ANIME") "Anime" else "Manga") }) { Text("View all") }
                }
                if (section.cards.isEmpty()) Text("No titles available.", Modifier.padding(horizontal = 18.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(section.cards, key = { it.id }) { media ->
                        AniPosterCard(media) { onMediaClick(if (type == "ANIME") "anime" else "manga", media.id.toString()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroCarousel(type: String, onBrowseClick: (String) -> Unit,
                                onMediaClick: (String, String) -> Unit, refreshKey: Int) {
    var slides by remember(type) { mutableStateOf<List<com.ryko.app.data.carousel.CarouselMedia>>(emptyList()) }
    var loading by remember(type) { mutableStateOf(true) }
    LaunchedEffect(type, refreshKey) {
        loading = true
        slides = try {
            com.ryko.app.data.carousel.GoogleSheetCarouselRepository.load(type, forceRefresh = refreshKey > 0)
        } catch (_: Exception) {
            emptyList()
        }
        loading = false
    }
    val pager = rememberPagerState(pageCount = { slides.size })
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (slides.isNotEmpty()) {
            HorizontalPager(state = pager, contentPadding = PaddingValues(horizontal = 18.dp), pageSpacing = 12.dp) { page ->
                val item = slides[page]
                var useFallbackBanner by remember(item.id, item.bannerUrl) { mutableStateOf(false) }
                val displayedBanner = if (useFallbackBanner && item.fallbackBannerUrl.isNotBlank()) {
                    item.fallbackBannerUrl
                } else {
                    item.bannerUrl
                }
                val context = LocalContext.current
                val imageRequest = remember(displayedBanner) {
                    ImageRequest.Builder(context)
                        .data(displayedBanner)
                        .httpHeaders(
                            NetworkHeaders.Builder()
                                .set("User-Agent", "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                                .set("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                                .build()
                        )
                        .build()
                }
                Card(onClick = { onMediaClick(if (type == "ANIME") "anime" else "manga", item.id.toString()) },
                    modifier = Modifier.fillMaxWidth().height(218.dp), shape = RoundedCornerShape(28.dp)) {
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            onError = {
                                if (!item.custom && !useFallbackBanner && item.fallbackBannerUrl.isNotBlank() &&
                                    item.fallbackBannerUrl != item.bannerUrl) {
                                    useFallbackBanner = true
                                }
                            }
                        )
                        if (item.title.isNotBlank()) {
                            val fade = if (item.custom) {
                                listOf(
                                    androidx.compose.ui.graphics.Color.Transparent,
                                    androidx.compose.ui.graphics.Color(0x55000000),
                                    androidx.compose.ui.graphics.Color(0x88000000)
                                )
                            } else {
                                listOf(
                                    androidx.compose.ui.graphics.Color.Transparent,
                                    androidx.compose.ui.graphics.Color(0x44000000),
                                    androidx.compose.ui.graphics.Color(0x77000000)
                                )
                            }
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(fade)))
                        }
                        Column(
                            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            item.title.takeIf { it.isNotBlank() }?.let { title ->
                                Text(
                                    title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = androidx.compose.ui.graphics.Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(slides.size) { index ->
                    Box(Modifier.padding(horizontal = 3.dp)
                        .size(if (pager.currentPage == index) 18.dp else 6.dp, 6.dp)
                        .clip(CircleShape)
                        .background(if (pager.currentPage == index) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant))
                }
            }
        } else {
            Card(
                onClick = { onBrowseClick(if (type == "ANIME") "Anime" else "Manga") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(190.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Box(Modifier.fillMaxSize().padding(22.dp), contentAlignment = Alignment.CenterStart) {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text(if (loading) "LOADING DISCOVER" else "RYKO DISCOVERY",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold)
                        Text("Discover your next favourite", style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold)
                        Text("Explore trending titles from AniList.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = { onBrowseClick(if (type == "ANIME") "Anime" else "Manga") }) {
                            Text("Explore now")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AniPosterCard(media: AniMedia, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.width(122.dp), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (media.cover.isNotBlank()) AsyncImage(media.cover, media.title,
                Modifier.fillMaxWidth().aspectRatio(2f / 3f), contentScale = ContentScale.Crop)
            else Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center) { Text("RYKO", fontWeight = FontWeight.Black) }
            Text(media.title, Modifier.padding(horizontal = 9.dp).padding(bottom = 9.dp),
                style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
