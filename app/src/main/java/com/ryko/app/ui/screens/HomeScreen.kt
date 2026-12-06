package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ryko.app.ui.components.RykoFeaturedCard
import com.ryko.app.ui.components.RykoPosterCard
import com.ryko.app.ui.components.RykoSearchSurface
import com.ryko.app.ui.components.RykoSectionHeader

private data class PreviewTitle(val name: String, val type: String)

@Composable
fun HomeScreen(
    onSearchClick: () -> Unit,
    onOpenDetails: (mediaType: String, title: String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("RYKO", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("Find your next favourite.", style = MaterialTheme.typography.headlineMedium)
            }
        }
        item { RykoSearchSurface(onClick = onSearchClick) }
        item {
            RykoFeaturedCard(
                eyebrow = "Your anime & manga space",
                title = "Stories worth getting lost in.",
                description = "Discover anime, manga, manhwa and manhua in one place.",
            )
        }
        item { RykoSectionHeader(title = "Trending anime", supportingText = "Your next watch could be here") }
        item {
            PreviewPosterRow(
                titles = listOf(
                    PreviewTitle("Anime catalogue", "anime"),
                    PreviewTitle("Seasonal picks", "anime"),
                    PreviewTitle("Popular series", "anime"),
                ),
                onOpenDetails = onOpenDetails,
            )
        }
        item { RykoSectionHeader(title = "Trending manga", supportingText = "Manga, manhwa and manhua") }
        item {
            PreviewPosterRow(
                titles = listOf(
                    PreviewTitle("Manga catalogue", "manga"),
                    PreviewTitle("Manhwa picks", "manga"),
                    PreviewTitle("Reader favourites", "manga"),
                ),
                onOpenDetails = onOpenDetails,
            )
        }
        item { RykoSectionHeader(title = "Explore Ryko", supportingText = "A unified home for your stories") }
        item {
            Text(
                "These are preview cards. Real titles, covers and rankings will load after AniList integration.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PreviewPosterRow(
    titles: List<PreviewTitle>,
    onOpenDetails: (mediaType: String, title: String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(end = 8.dp)) {
        items(titles, key = { "${it.type}-${it.name}" }) { item ->
            RykoPosterCard(
                title = item.name,
                subtitle = "Open preview details",
                onClick = { onOpenDetails(item.type, item.name) },
            )
        }
    }
}
