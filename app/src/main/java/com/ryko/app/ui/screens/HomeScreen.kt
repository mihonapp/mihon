package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private enum class HomeMode { Anime, Manga }

private data class HomeSectionData(
    val title: String,
    val subtitle: String,
    val cards: List<String>,
)

private data class HeroSlide(
    val eyebrow: String,
    val title: String,
    val description: String,
)

private val heroSlides = listOf(
    HeroSlide(
        eyebrow = "WELCOME TO RYKO",
        title = "Your next story starts here.",
        description = "Explore anime, manga, manhwa and manhua in one place.",
    ),
    HeroSlide(
        eyebrow = "FIND YOUR NEXT WATCH",
        title = "A world of anime to explore.",
        description = "Browse trending series, seasonal releases and fan favourites.",
    ),
    HeroSlide(
        eyebrow = "TURN THE PAGE",
        title = "Stories beyond the screen.",
        description = "Discover manga, manhwa and manhua from one home.",
    ),
)

private val animeSections = listOf(
    HomeSectionData("Trending Anime", "What fans are exploring", listOf("Trending picks", "Popular this week", "Top rated")),
    HomeSectionData("Popular Anime", "Series worth checking out", listOf("Fan favourites", "Top series", "Hidden gems")),
    HomeSectionData("Recently Updated", "The latest episode updates", listOf("New episodes", "Recently aired", "Latest releases")),
    HomeSectionData("Seasonal Anime", "Current and upcoming seasons", listOf("This season", "New premieres", "Returning series")),
    HomeSectionData("Recently Added", "Fresh additions to the catalogue", listOf("New to Ryko", "Fresh additions", "Recently indexed")),
)

private val mangaSections = listOf(
    HomeSectionData("Trending Manga", "Stories readers are exploring", listOf("Trending manga", "Trending manhwa", "Trending manhua")),
    HomeSectionData("Popular Manga", "Reader favourites", listOf("Popular manga", "Top rated", "Hidden gems")),
    HomeSectionData("Recently Updated", "The latest chapter updates", listOf("New chapters", "Recently updated", "Latest releases")),
    HomeSectionData("Manhwa & Manhua", "Explore more beyond manga", listOf("Popular manhwa", "Popular manhua", "New series")),
    HomeSectionData("Recently Added", "Fresh additions to the catalogue", listOf("New to Ryko", "Fresh additions", "Recently indexed")),
)

@Composable
fun HomeScreen(
    onSearchClick: () -> Unit,
    onBrowseClick: (String) -> Unit,
    onMediaClick: (String, String) -> Unit,
) {
    var selectedMode by rememberSaveable { mutableStateOf(HomeMode.Anime) }
    val animeListState = rememberLazyListState()
    val mangaListState = rememberLazyListState()

    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        HomeTopBar(onSearchClick = onSearchClick)
        HomeModeSelector(
            selectedMode = selectedMode,
            onSelect = { selectedMode = it },
        )

        when (selectedMode) {
            HomeMode.Anime -> HomeFeed(
                listState = animeListState,
                sections = animeSections,
                mediaType = "ANIME",
                onBrowseClick = { onBrowseClick("Anime") },
                onMediaClick = onMediaClick,
            )
            HomeMode.Manga -> HomeFeed(
                listState = mangaListState,
                sections = mangaSections,
                mediaType = "MANGA",
                onBrowseClick = { onBrowseClick("Manga") },
                onMediaClick = onMediaClick,
            )
        }
    }
}

@Composable
private fun HomeTopBar(onSearchClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "RYKO",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Anime & Manga",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onSearchClick) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Search anime and manga",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun HomeModeSelector(
    selectedMode: HomeMode,
    onSelect: (HomeMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HomeMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            Surface(
                onClick = { onSelect(mode) },
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(18.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = mode.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeFeed(
    listState: LazyListState,
    sections: List<HomeSectionData>,
    mediaType: String,
    onBrowseClick: (String) -> Unit,
    onMediaClick: (String, String) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item(key = "featured-carousel") {
            HomeHeroCarousel(onBrowseClick = { onBrowseClick(if (mediaType == "ANIME") "Anime" else "Manga") })
        }

        items(sections, key = { it.title }) { section ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = section.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { onBrowseClick(if (mediaType == "ANIME") "Anime" else "Manga") }) {
                        Text("View all")
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(section.cards, key = { "$mediaType-$it" }) { cardTitle ->
                        HomePosterPlaceholder(
                            title = cardTitle,
                            mediaType = mediaType,
                            onClick = {
                                val routeType = if (mediaType == "ANIME") "anime" else "manga"
                                onMediaClick(routeType, cardTitle.toSlug())
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroCarousel(onBrowseClick: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { heroSlides.size })

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 18.dp),
            pageSpacing = 12.dp,
        ) { page ->
            val slide = heroSlides[page]
            Card(
                modifier = Modifier.fillMaxWidth().height(222.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                onClick = onBrowseClick,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.colorScheme.tertiaryContainer,
                                ),
                            ),
                        )
                        .padding(22.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Text(
                            text = slide.eyebrow,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = slide.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(1.dp))
                        Button(onClick = onBrowseClick) {
                            Text("Explore now")
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(heroSlides.size) { index ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (pagerState.currentPage == index) 18.dp else 6.dp, 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (pagerState.currentPage == index) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                )
            }
        }
    }
}

@Composable
private fun HomePosterPlaceholder(
    title: String,
    mediaType: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.width(120.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp, pressedElevation = 4.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        ),
                    )
                    .padding(10.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                ) {
                    Text(
                        text = mediaType,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = title,
                modifier = Modifier.padding(horizontal = 9.dp).padding(bottom = 10.dp),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


private fun String.toSlug(): String = lowercase()
    .replace(Regex("[^a-z0-9]+"), "-")
    .trim('-')
