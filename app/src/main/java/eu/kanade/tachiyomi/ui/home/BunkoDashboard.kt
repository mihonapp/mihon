package eu.kanade.tachiyomi.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.material3.FilterChip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import eu.kanade.tachiyomi.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.history.HistoryUiModel
import eu.kanade.tachiyomi.ui.history.HistoryViewModel
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.updates.DailyReleasesScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.core.navigation.DownloadQueueRoute
import mihon.core.navigation.ExtensionStoresRoute
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.domain.manga.model.Manga

@Composable
fun FolioDashboard(
    onExtensions: () -> Unit,
    onLibrary: () -> Unit,
    onHistory: () -> Unit,
    onUpdates: () -> Unit,
    onBrowse: () -> Unit,
) {
    val context = LocalContext.current
    val graph = context.appGraph
    val navigator = LocalNavigator.current
    val historyViewModel = metroViewModel<HistoryViewModel>()
    val historyState by historyViewModel.state.collectAsStateWithLifecycle()
    val recent = historyState.list.orEmpty().filterIsInstance<HistoryUiModel.Item>()
        .map { it.item }.distinctBy { it.mangaId }.take(8)
    var favorites by remember { mutableStateOf<List<Manga>?>(null) }
    var loadError by remember { mutableStateOf(false) }
    var daily by rememberSaveable { mutableStateOf(false) }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val background = if (dark) Color(0xFF101014) else Color(0xFFF8F7F2)
    val panel = if (dark) Color(0xFF222229) else Color(0xFFECEBE5)
    val ink = if (dark) Color(0xFFF9F9F4) else Color(0xFF1A1920)
    val muted = if (dark) Color(0xFFBABAC5) else Color(0xFF585861)
    val lime = Color(0xFFD0FA74)
    val accent = if (dark) lime else Color(0xFF4B5926)
    var alphabetical by rememberSaveable { mutableStateOf(false) }
    val shelf = remember(favorites, alphabetical) {
        val titles = favorites.orEmpty()
        if (alphabetical) titles.sortedBy { it.title.lowercase() } else titles.sortedByDescending { it.favoriteAt }
    }

    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
        try {
            favorites = withContext(Dispatchers.IO) { graph.getFavorites.await() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadError = true
        }
    }

    if (daily) {
        BackHandler { daily = false }
        DailyReleasesScreen(onBack = { daily = false })
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(background).statusBarsPadding(),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(painterResource(R.drawable.folio_mark), null, Modifier.width(38.dp).height(38.dp))
                Text("Folio", color = ink, fontWeight = FontWeight.Black, fontSize = 30.sp,
                    letterSpacing = (-1).sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
                TextButton(onClick = { navigator.push(DownloadQueueRoute) }) {
                    Text("Downloads", color = ink)
                }
            }
        }
        item {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp)).background(panel)
                    .clickable { navigator.push(GlobalSearchRoute()) }.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(painterResource(R.drawable.folio_search), null, Modifier.width(22.dp).height(22.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink))
                Text("Search all sources", color = muted, modifier = Modifier.padding(start = 12.dp))
            }
        }
        if (recent.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF27263A), Color(0xFF363650))))
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("FOLIO   /   01", color = lime, letterSpacing = 2.sp, style = MaterialTheme.typography.labelMedium)
                    Text(if (shelf.isEmpty()) "Find your first read" else "Choose your next read",
                        color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(if (shelf.isEmpty()) "Add your extension repository URL, then install sources from Extensions."
                        else "Open a chapter and return here to pick up where you left off.", color = Color(0xFFDEDDEA))
                    Button(onClick = if (shelf.isEmpty()) { { navigator.push(ExtensionStoresRoute) } } else onLibrary,
                        colors = ButtonDefaults.buttonColors(containerColor = lime, contentColor = Color.Black)) {
                        Text(if (shelf.isEmpty()) "Manage repositories" else "Open library")
                    }
                }
            }
        } else {
            item {
                Column(Modifier.padding(horizontal = 18.dp)) {
                    SectionTitle("Keep reading", "History", ink, accent, onHistory)
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recent, key = { it.mangaId }) { entry ->
                        Box(Modifier.fillParentMaxWidth(if (recent.size > 1) 0.9f else 1f)
                            .clip(RoundedCornerShape(24.dp)).background(Color(0xFF242431))) {
                            AsyncImage(model = entry.coverData, contentDescription = null,
                                contentScale = ContentScale.Crop, alpha = 0.3f, modifier = Modifier.matchParentSize())
                            Row(
                                modifier = Modifier.fillMaxWidth().background(Brush.horizontalGradient(
                                    listOf(Color(0x30212130), Color(0xF2191922)))).padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AsyncImage(model = entry.coverData, contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.width(92.dp).height(138.dp).clip(RoundedCornerShape(12.dp))
                                        .clickable { navigator.push(MangaRoute(entry.mangaId)) })
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Chapter ${entry.chapterNumber.toString().removeSuffix(".0")}", color = lime,
                                        style = MaterialTheme.typography.labelLarge)
                                    Text(entry.title, color = Color.White, fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    Button(onClick = { context.startActivity(ReaderActivity.newIntent(context, entry.mangaId, entry.chapterId)) },
                                        colors = ButtonDefaults.buttonColors(containerColor = lime, contentColor = Color.Black)) {
                                        Text("Resume")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Shortcut("Latest", panel, ink) { daily = true } }
                item { Shortcut("Sources", panel, ink, onBrowse) }
                item { Shortcut("Extensions", panel, ink, onExtensions) }
                item { Shortcut("Repositories", panel, ink) { navigator.push(ExtensionStoresRoute) } }
                item { Shortcut("Updates", panel, ink, onUpdates) }
                item { Shortcut("History", panel, ink, onHistory) }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp)) {
                SectionTitle("My shelf", "Library", ink, accent, onLibrary)
                when {
                    loadError -> Text("Open Library to reload your collection.", color = muted)
                    favorites == null -> Text("Loading…", color = muted)
                    shelf.isEmpty() -> Text("Titles you add to your library will appear here.", color = muted)
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = !alphabetical, onClick = { alphabetical = false }, label = { Text("Newest") })
                        FilterChip(selected = alphabetical, onClick = { alphabetical = true }, label = { Text("A–Z") })
                        Text("${shelf.size} saved", color = muted, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (shelf.isNotEmpty()) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shelf.take(30), key = { it.id }) { manga ->
                        CoverTile(manga, manga.title, ink) { navigator.push(MangaRoute(manga.id)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Shortcut(label: String, panel: Color, ink: Color, action: () -> Unit) {
    Text(label, color = ink, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(panel).clickable(onClick = action)
            .padding(horizontal = 16.dp, vertical = 16.dp))
}

@Composable
private fun SectionTitle(title: String, action: String, ink: Color, accent: Color, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action.isNotEmpty()) TextButton(onClick = onClick) { Text(action, color = accent) }
    }
}

@Composable
private fun CoverTile(model: Any, title: String, ink: Color, onClick: () -> Unit) {
    Column(modifier = Modifier.width(114.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        AsyncImage(
            model = model,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)),
        )
        Text(title, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
    }
}
