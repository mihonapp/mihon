package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.updates.DailyReleasesScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.domain.manga.model.Manga

private val Gold = Color(0xFFE8C581)
private val Midnight = Color(0xFF101321)
private val Panel = Color(0xFF202238)
private val Violet = Color(0xFF3C305C)

@Composable
fun BunkoHome(onLibrary: () -> Unit, onHistory: () -> Unit, onBrowse: () -> Unit) {
    val context = LocalContext.current
    val graph = context.appGraph
    val navigator = LocalNavigator.current
    var favorites by remember { mutableStateOf(emptyList<Manga>()) }
    var daily by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
        favorites = try {
            withContext(Dispatchers.IO) { graph.getFavorites.await() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold,
            onPrimary = Midnight,
            background = Midnight,
            surface = Panel,
            onSurface = Color(0xFFF5EBDD),
        ),
    ) {
        if (daily) {
            Box(modifier = Modifier.fillMaxSize().background(Midnight)) {
                DailyReleasesScreen(onBack = { daily = false })
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().background(Midnight).statusBarsPadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("✧", color = Gold, style = MaterialTheme.typography.headlineSmall)
                        Text("Bunko", color = Gold, fontFamily = FontFamily.Serif, style = MaterialTheme.typography.displayMedium)
                        Text("— Magical Grimoire —", color = Gold, fontFamily = FontFamily.Serif)
                    }
                }
                item {
                    OutlinedButton(
                        onClick = { navigator.push(GlobalSearchRoute()) },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, Gold),
                    ) {
                        Text("⌕   Search manga, manhwa or series")
                    }
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Gold.copy(alpha = 0.65f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .background(Brush.linearGradient(listOf(Panel, Violet, Midnight)))
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("✦  YOUR GRIMOIRE", color = Gold, style = MaterialTheme.typography.labelMedium)
                                Text("Every story is a spell", color = Color.White, fontFamily = FontFamily.Serif, style = MaterialTheme.typography.headlineMedium)
                                Text("Discover your next adventure.", color = Color(0xFFD9CEE7))
                                TextButton(onClick = onBrowse) { Text("Explore sources  →") }
                            }
                            Text("☾", color = Gold, style = MaterialTheme.typography.displayLarge)
                        }
                    }
                }
                item {
                    BunkoSection("Continue reading", "History", onHistory)
                    Text("Return to the stories you last opened.", color = Color(0xFFD9CEE7))
                }
                item {
                    BunkoSection("Recent releases", "See all", { daily = true })
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { daily = true },
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        border = BorderStroke(1.dp, Gold.copy(alpha = 0.4f)),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("✧  Discover the latest chapters", color = Gold, style = MaterialTheme.typography.titleMedium)
                            Text("Explore recent titles across your enabled sources.")
                        }
                    }
                }
                item {
                    BunkoSection("Your collection", "See all", onLibrary)
                    Text("${favorites.size} saved series", color = Gold)
                }
                item {
                    if (favorites.isEmpty()) {
                        Text("Your grimoire is empty. Add a story from Browse.", color = Color(0xFFD9CEE7))
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(favorites.take(16), key = { it.id }) { manga ->
                                Column(
                                    modifier = Modifier.width(112.dp).clickable { navigator.push(MangaRoute(manga.id)) },
                                ) {
                                    AsyncImage(
                                        model = manga,
                                        contentDescription = manga.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(154.dp).clip(RoundedCornerShape(12.dp)),
                                    )
                                    Text(manga.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                item {
                    TextButton(onClick = onBrowse, modifier = Modifier.fillMaxWidth()) {
                        Text("Browse popular titles  →")
                    }
                }
            }
        }
    }
}

@Composable
private fun BunkoSection(title: String, action: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Gold, fontFamily = FontFamily.Serif, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(action) }
    }
}
