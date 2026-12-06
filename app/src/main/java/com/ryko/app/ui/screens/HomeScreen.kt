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

@Composable
fun HomeScreen(onSearchClick: () -> Unit, onOpenDetails: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    "RYKO",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Find your next favourite.",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }
        item { RykoSearchSurface(onClick = onSearchClick) }
        item {
            androidx.compose.material3.OutlinedButton(
                onClick = onOpenDetails,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Preview anime / manga details page")
            }
        }
        item {
            RykoFeaturedCard(
                eyebrow = "Your anime & manga space",
                title = "Stories worth getting lost in.",
                description = "Discover anime, manga, manhwa and manhua in one place.",
            )
        }
        item {
            RykoSectionHeader(
                title = "Trending anime",
                supportingText = "Your next watch could be here",
            )
        }
        item {
            PreviewPosterRow(
                titles = listOf("Anime catalogue", "Seasonal picks", "Popular series"),
                subtitle = "AniList catalogue coming in Step 3",
            )
        }
        item {
            RykoSectionHeader(
                title = "Trending manga",
                supportingText = "Manga, manhwa and manhua",
            )
        }
        item {
            PreviewPosterRow(
                titles = listOf("Manga catalogue", "Manhwa picks", "Reader favourites"),
                subtitle = "Live catalogue coming soon",
            )
        }
        item {
            RykoSectionHeader(
                title = "Explore Ryko",
                supportingText = "A unified home for your stories",
            )
        }
        item {
            Text(
                "The cards above are design previews. Real titles, covers and rankings will load after the AniList integration.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PreviewPosterRow(titles: List<String>, subtitle: String) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(end = 8.dp),
    ) {
        items(titles) { title ->
            RykoPosterCard(title = title, subtitle = subtitle)
        }
    }
}
