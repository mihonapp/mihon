package mihon.desktop.ui.genre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.CoverCard
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.util.findCloudflareChallenge
import mihon.desktop.ui.util.saveNetworkManga
import mihon.domain.discover.ContentFilterConfig
import mihon.domain.discover.containsGenre
import mihon.domain.discover.favoriteGenresPreference
import mihon.domain.discover.hideHentaiPreference
import mihon.domain.discover.hideViolencePreference
import mihon.domain.discover.languagePriorityPreference
import mihon.domain.discover.searchGenre
import mihon.domain.discover.toggledFavorite

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenreBrowseScreen(
    container: DesktopAppContainer,
    genre: String,
    onBack: () -> Unit,
    onOpenManga: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    val allSources by container.sourceManager.sources.collectAsState(initial = emptyList())
    val priorityPref = remember(container) { languagePriorityPreference(container.preferenceStore) }
    val languagePriority by priorityPref.changes().collectAsState(initial = priorityPref.get())
    val hideHentaiPref = remember(container) { hideHentaiPreference(container.preferenceStore) }
    val hideViolencePref = remember(container) { hideViolencePreference(container.preferenceStore) }
    val hideHentai by hideHentaiPref.changes().collectAsState(initial = hideHentaiPref.get())
    val hideViolence by hideViolencePref.changes().collectAsState(initial = hideViolencePref.get())
    val contentFilter = ContentFilterConfig(hideHentai = hideHentai, hideViolence = hideViolence)
    val sources = browsableSources(allSources, languagePriority, contentFilter)

    val favoritesPref = remember(container) { favoriteGenresPreference(container.preferenceStore) }
    val favorites by favoritesPref.changes().collectAsState(initial = favoritesPref.get())
    val isFavorite = favorites.containsGenre(genre)

    var selectedSourceId by remember(genre) { mutableStateOf<Long?>(null) }
    val source = sources.firstOrNull { it.id == selectedSourceId } ?: sources.firstOrNull()

    var items by remember(genre, source?.id) { mutableStateOf<List<SManga>>(emptyList()) }
    var page by remember(genre, source?.id) { mutableIntStateOf(1) }
    var hasNextPage by remember(genre, source?.id) { mutableStateOf(false) }
    var isLoading by remember(genre, source?.id) { mutableStateOf(false) }
    var errorMessage by remember(genre, source?.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    fun loadPage(targetSource: CatalogueSource, targetPage: Int) {
        scope.launch {
            isLoading = true
            errorMessage = null
            try {
                val result = withContext(Dispatchers.IO) {
                    targetSource.searchGenre(genre, targetPage, contentFilter)
                }
                val knownUrls = items.mapTo(HashSet()) { it.url }
                items = if (targetPage == 1) result.mangas else items + result.mangas.filterNot { it.url in knownUrls }
                page = targetPage
                hasNextPage = result.hasNextPage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val challenge = e.findCloudflareChallenge()
                if (challenge != null) {
                    onCloudflareChallenge(challenge.url) { loadPage(targetSource, targetPage) }
                } else {
                    errorMessage = e.message ?: e::class.simpleName ?: "Erro desconhecido"
                }
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(genre, source?.id) {
        if (source != null) loadPage(source, targetPage = 1)
    }

    fun openManga(sourceId: Long, manga: SManga) {
        scope.launch {
            try {
                onOpenManga(saveNetworkManga(container, sourceId, manga).id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onShowMessage("Erro ao abrir mangá: ${e.message ?: e::class.simpleName}")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(genre) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    IconButton(onClick = { favoritesPref.set(toggledFavorite(favorites, genre)) }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = if (isFavorite) "Tirar dos favoritos" else "Adicionar aos favoritos",
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sources, key = { it.id }) { option ->
                    FilterChip(
                        selected = option.id == source?.id,
                        onClick = { selectedSourceId = option.id },
                        label = { Text(option.name) },
                    )
                }
            }

            val visibleItems = items.filterNot { contentFilter.shouldHideManga(it.title, it.genre, it.description) }
            when {
                source == null -> CenteredMessage("Instale uma fonte para navegar por gênero.")
                isLoading && items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }

                errorMessage != null && items.isEmpty() -> CenteredMessage(errorMessage.orEmpty()) {
                    Button(onClick = { loadPage(source, targetPage = 1) }) { Text("Tentar novamente") }
                }

                visibleItems.isEmpty() -> CenteredMessage("Nada de $genre em ${source.name}.")
                else -> Box(modifier = Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(150.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(visibleItems, key = { it.url }) { manga ->
                            CoverCard(
                                title = manga.title,
                                coverUrl = manga.thumbnail_url,
                                onClick = { openManga(source.id, manga) },
                            )
                        }

                        if (hasNextPage) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Button(enabled = !isLoading, onClick = { loadPage(source, page + 1) }) {
                                        if (isLoading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Text("Carregar mais")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    DesktopVerticalScrollbar(
                        gridState = gridState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CenteredMessage(message: String, action: @Composable () -> Unit = {}) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            action()
        }
    }
}
