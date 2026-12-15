package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.domain.manga.model.Manga

private val ink = Color(0xFF101425)
private val gold = Color(0xFFE7C481)
private val ivory = Color(0xFFF5EFE2)

@Composable
fun BunkoDashboard(
    onLibrary: () -> Unit,
    onHistory: () -> Unit,
    onUpdates: () -> Unit,
    onBrowse: () -> Unit,
) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    var favorites by remember { mutableStateOf(emptyList<Manga>()) }
    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
        favorites = withContext(Dispatchers.IO) { context.appGraph.getFavorites.await() }
    }
    Column(
        modifier = Modifier.fillMaxSize().background(ink).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("✦  Bunko", color = gold, fontSize = 44.sp, fontFamily = FontFamily.Serif)
        Text("M A G I C A L   G R I M O I R E", color = ivory, fontSize = 12.sp)
        GrimoireCard("Search your next adventure", "Search manga, manhwa and more", { navigator.push(GlobalSearchRoute()) })
        Box(
            modifier = Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(Color(0xFF35264E), Color(0xFF151C36))),
                RoundedCornerShape(20.dp),
            ).border(1.dp, gold, RoundedCornerShape(20.dp)).clickable(onClick = onBrowse).padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("✧  THE ENCHANTED ARCHIVE", color = gold, fontSize = 12.sp)
                Text("A new world\nawaits.", color = ivory, fontSize = 32.sp, fontFamily = FontFamily.Serif)
                Text("Explore your reading sources  →", color = gold)
            }
        }
        GrimoireCard("Continue reading", "Return to your reading history", onHistory)
        Text("Your collection", color = gold, fontSize = 24.sp, fontFamily = FontFamily.Serif)
        if (favorites.isEmpty()) {
            Text("Your grimoire is empty. Discover a story to begin.", color = ivory)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(favorites.take(12), key = { it.id }) { manga ->
                    Column(modifier = Modifier.width(112.dp).clickable { navigator.push(MangaRoute(manga.id)) }) {
                        AsyncImage(model = manga.thumbnailUrl, contentDescription = manga.title, modifier = Modifier.fillMaxWidth().height(152.dp))
                        Text(manga.title, color = ivory, maxLines = 2, fontSize = 13.sp)
                    }
                }
            }
        }
        GrimoireCard("Latest releases", "Library chapters and global discovery", onUpdates)
        GrimoireCard("Explore & extensions", "Find new stories and manage sources", onBrowse)
        GrimoireCard("Library", "${favorites.size} saved series", onLibrary)
    }
}

@Composable
private fun GrimoireCard(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().background(Color(0xFF1B2239), RoundedCornerShape(14.dp))
            .border(1.dp, gold.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = gold, fontSize = 20.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium)
        Text(subtitle, color = ivory, fontSize = 13.sp)
    }
}
