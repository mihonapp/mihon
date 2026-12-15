package eu.kanade.tachiyomi.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.domain.manga.model.Manga

@Composable
fun BunkoDashboard(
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
    val background = if (dark) Color(0xFF0C1119) else Color(0xFFF4F6FA)
    val panel = if (dark) Color(0xFF161F2C) else Color.White
    val ink = if (dark) Color(0xFFF2F6FC) else Color(0xFF152133)
    val muted = if (dark) Color(0xFFABB8CA) else Color(0xFF52627A)
    val accent = if (dark) Color(0xFF65E3D5) else Color(0xFF006C69)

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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("bunko.", color = ink, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Your reading space", color = muted, style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = { navigator.push(GlobalSearchRoute()) }) {
                    Text("Search", color = accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(panel).clickable { navigator.push(GlobalSearchRoute()) }.padding(18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Search manga, manhwa, manhua", color = muted, modifier = Modifier.weight(1f))
                Text("→", color = accent, fontSize = 22.sp)
            }
        }
        item {
            SectionTitle("Continue reading", "History", ink, accent, onHistory)
            if (recent.isEmpty()) {
                DashboardTile("Pick up where you left off", "Your recent chapters will appear here.", panel, ink, muted, onHistory)
            } else {
                val last = recent.first()
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF172D42), Color(0xFF143B43))))
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = last.coverData,
                        contentDescription = last.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(94.dp).height(132.dp).clip(RoundedCornerShape(12.dp))
                            .clickable { navigator.push(MangaRoute(last.mangaId)) },
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("LAST READ", color = Color(0xFF65E3D5), style = MaterialTheme.typography.labelMedium)
                        Text(last.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("Chapter ${last.chapterNumber}", color = Color(0xFFC4D6E4))
                        Button(
                            onClick = { context.startActivity(ReaderActivity.newIntent(context, last.mangaId, last.chapterId)) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF65E3D5), contentColor = Color(0xFF092B30)),
                        ) { Text("Resume") }
                    }
                }
                if (recent.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
                        items(recent.drop(1), key = { it.mangaId }) { entry ->
                            CoverTile(entry.coverData, entry.title, ink) { navigator.push(MangaRoute(entry.mangaId)) }
                        }
                    }
                }
            }
        }
        item {
            SectionTitle("Discover", "Browse", ink, accent, onBrowse)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DashboardTile("Latest", "Across your sources", panel, ink, muted) { daily = true }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DashboardTile("Sources", "Explore and install", panel, ink, muted, onBrowse)
                }
            }
        }
        item {
            SectionTitle("Your library", "View all", ink, accent, onLibrary)
            val saved = favorites
            when {
                loadError -> Text("Could not load your collection. Open Library to try again.", color = muted)
                saved == null -> Text("Loading your library…", color = muted)
                saved.isEmpty() -> DashboardTile("Start your collection", "Find and save a title you love.", panel, ink, muted, onBrowse)
                else -> {
                    Text("${saved.size} saved titles", color = muted, modifier = Modifier.padding(bottom = 10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(saved.take(20), key = { it.id }) { manga ->
                            CoverTile(manga, manga.title, ink) { navigator.push(MangaRoute(manga.id)) }
                        }
                    }
                }
            }
        }
        item {
            SectionTitle("Quick access", "", ink, accent, {})
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DashboardTile("Updates", "New library chapters", panel, ink, muted, onUpdates)
                }
                Column(modifier = Modifier.weight(1f)) {
                    DashboardTile("Downloads", "Manage offline reading", panel, ink, muted) { navigator.push(DownloadQueueRoute) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, action: String, ink: Color, accent: Color, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action.isNotEmpty()) TextButton(onClick = onClick) { Text(action, color = accent) }
    }
}

@Composable
private fun DashboardTile(title: String, subtitle: String, panel: Color, ink: Color, muted: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(panel)
            .clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, color = ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, color = muted, style = MaterialTheme.typography.bodySmall)
        Text("→", color = ink)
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
