package com.ryko.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun MediaDetailsScreen(title: String, mediaType: String, onBack: () -> Unit) {
    var isSaved by remember { mutableStateOf(false) }
    var isFavourite by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val isAnime = mediaType.equals("anime", ignoreCase = true)
    val typeLabel = if (isAnime) "ANIME" else "MANGA"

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
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                    Row {
                        AnimatedActionIcon(
                            active = isFavourite,
                            inactiveIcon = Icons.Outlined.FavoriteBorder,
                            activeIcon = Icons.Filled.Favorite,
                            activeTint = MaterialTheme.colorScheme.primary,
                            description = if (isFavourite) "Remove favourite" else "Add favourite",
                            onClick = { isFavourite = !isFavourite },
                        )
                        AnimatedActionIcon(
                            active = isSaved,
                            inactiveIcon = Icons.Outlined.BookmarkBorder,
                            activeIcon = Icons.Filled.Bookmark,
                            activeTint = MaterialTheme.colorScheme.primary,
                            description = if (isSaved) "Remove from library" else "Save to library",
                            onClick = { isSaved = !isSaved },
                        )
                    }
                }
                Row(
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Surface(
                        modifier = Modifier.size(width = 108.dp, height = 152.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        tonalElevation = 4.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("RYKO", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(50)) {
                            Text(typeLabel, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("Preview • Catalogue data will be connected later",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetaPill("Score —")
                    MetaPill("Status —")
                    MetaPill(if (isAnime) "Episodes —" else "Chapters —")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { isSaved = !isSaved }, modifier = Modifier.weight(1f)) {
                        AnimatedContent(targetState = isSaved, transitionSpec = {
                            (fadeIn(tween(160)) + scaleIn(tween(180))) togetherWith fadeOut(tween(100))
                                .using(SizeTransform(clip = false))
                        }, label = "library-button-content") { saved ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(if (saved) "In Library" else "Add to Library")
                            }
                        }
                    }
                    OutlinedButton(onClick = { isFavourite = !isFavourite }) {
                        Icon(if (isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Toggle favourite", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Genres", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Action", "Adventure", "Fantasy").forEach { genre ->
                        FilterChip(selected = false, onClick = {}, label = { Text(genre) })
                    }
                }
            }
        }
        item {
            TabRow(selectedTabIndex = selectedTab) {
                listOf("Overview", if (isAnime) "Characters" else "Staff", "Related").forEachIndexed { index, label ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(label) })
                }
            }
        }
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (selectedTab) {
                    0 -> {
                        Text("Synopsis", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("The synopsis, release information, genres, format, season and other catalogue details will appear here after the AniList connection is added.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DetailsInfoCard("Information", listOf(
                            "Format" to if (isAnime) "TV / Movie / OVA" else "Manga / Manhwa / Manhua",
                            "Release" to "—", "Status" to "—",
                            "Studios" to if (isAnime) "—" else "Not applicable",
                            "Source" to "AniList",
                        ))
                    }
                    1 -> DetailsInfoCard(if (isAnime) "Main characters" else "Creators",
                        listOf("Catalogue data" to "Will load from AniList"))
                    else -> DetailsInfoCard("Related titles",
                        listOf("Prequels, sequels and recommendations" to "Coming with catalogue integration"))
                }
            }
        }
        item {
            Text("This is a layout preview. Real scores, artwork, synopsis, characters, relations and progress will be populated from AniList.",
                modifier = Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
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
