package mihon.desktop.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.util.ContentFilterConfig
import mihon.desktop.ui.util.findCloudflareChallenge
import mihon.desktop.ui.util.hideHentaiPreference
import mihon.desktop.ui.util.hideViolencePreference
import mihon.desktop.ui.util.toDomainManga

private enum class BrowseMode {
    Popular,
    Latest,
    Search,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceBrowseScreen(
    container: DesktopAppContainer,
    sourceId: Long,
    onBack: () -> Unit,
    onOpenManga: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    var source by remember(sourceId) { mutableStateOf<Source?>(null) }
    var mode by remember(sourceId) { mutableStateOf(BrowseMode.Popular) }
    var searchInput by remember(sourceId) { mutableStateOf("") }
    var activeQuery by remember(sourceId) { mutableStateOf("") }

    var items by remember(sourceId) { mutableStateOf<List<SManga>>(emptyList()) }
    var page by remember(sourceId) { mutableIntStateOf(1) }
    var hasNextPage by remember(sourceId) { mutableStateOf(false) }
    var isLoading by remember(sourceId) { mutableStateOf(false) }
    var errorMessage by remember(sourceId) { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    val hideHentaiPref = remember(container) { hideHentaiPreference(container.preferenceStore) }
    val hideViolencePref = remember(container) { hideViolencePreference(container.preferenceStore) }
    val hideHentai by hideHentaiPref.changes().collectAsState(initial = hideHentaiPref.get())
    val hideViolence by hideViolencePref.changes().collectAsState(initial = hideViolencePref.get())
    val contentFilter = remember(hideHentai, hideViolence) {
        ContentFilterConfig(hideHentai = hideHentai, hideViolence = hideViolence)
    }
    val enrichedMetadata = remember(sourceId) { mutableStateMapOf<String, Pair<String?, String?>>() }

    LaunchedEffect(source, items, contentFilter.isActive) {
        val targetSource = source ?: return@LaunchedEffect
        if (!contentFilter.isActive || items.isEmpty()) return@LaunchedEffect
        val pending = items.filter { manga ->
            manga.genre.isNullOrBlank() && manga.url !in enrichedMetadata
        }
        if (pending.isEmpty()) return@LaunchedEffect

        val semaphore = Semaphore(3)
        withContext(Dispatchers.IO) {
            pending.map { manga ->
                async {
                    val cachedInDb = container.mangaRepository.getMangaByUrlAndSourceId(
                        url = manga.url,
                        sourceId = targetSource.id,
                    )
                    val dbGenres = cachedInDb?.genre?.joinToString(", ")
                    if (!dbGenres.isNullOrBlank()) {
                        withContext(Dispatchers.Main) {
                            enrichedMetadata[manga.url] = dbGenres to cachedInDb.description
                        }
                        return@async
                    }
                    semaphore.withPermit {
                        val details = try {
                            targetSource.getMangaUpdate(
                                manga = manga,
                                chapters = emptyList(),
                                fetchDetails = true,
                                fetchChapters = false,
                            ).manga
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                        withContext(Dispatchers.Main) {
                            enrichedMetadata[manga.url] = (details?.genre ?: "") to details?.description
                        }
                    }
                }
            }.awaitAll()
        }
    }

    val visibleItems = remember(items, contentFilter, enrichedMetadata.size) {
        items.filterNot { manga ->
            val enriched = enrichedMetadata[manga.url]
            contentFilter.shouldHideManga(
                title = manga.title,
                genre = enriched?.first?.ifBlank { null } ?: manga.genre,
                description = enriched?.second ?: manga.description,
            )
        }
    }

    fun loadPage(targetSource: Source, targetPage: Int, reset: Boolean) {
        scope.launch {
            isLoading = true
            errorMessage = null
            try {
                val result = withContext(Dispatchers.IO) {
                    when (mode) {
                        BrowseMode.Popular -> targetSource.getPopularManga(targetPage)
                        BrowseMode.Latest -> targetSource.getLatestUpdates(targetPage)
                        BrowseMode.Search -> {
                            val filters = targetSource.getFilterList()
                            contentFilter.applyToFilterList(filters)
                            targetSource.getSearchManga(
                                page = targetPage,
                                query = activeQuery,
                                filters = filters,
                            )
                        }
                    }
                }
                items = if (reset) {
                    result.mangas
                } else {
                    val existingUrls = items.mapTo(HashSet()) { it.url }
                    items + result.mangas.filterNot { it.url in existingUrls }
                }
                page = targetPage
                hasNextPage = result.hasNextPage
            } catch (e: Exception) {
                val challenge = e.findCloudflareChallenge()
                if (challenge != null) {
                    onCloudflareChallenge(challenge.url) {
                        loadPage(targetSource, targetPage, reset)
                    }
                } else {
                    errorMessage = e.message ?: e::class.simpleName ?: "Erro desconhecido"
                }
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(sourceId) {
        val loadedSource = withContext(Dispatchers.IO) {
            container.sourceManager.get(sourceId)
        }
        source = loadedSource
        if (loadedSource != null) {
            loadPage(loadedSource, targetPage = 1, reset = true)
        } else {
            errorMessage = "Fonte não encontrada (ID $sourceId)."
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = source?.name ?: "Fonte",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar",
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
            val activeSource = source
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = mode == BrowseMode.Popular,
                    onClick = {
                        if (mode != BrowseMode.Popular && activeSource != null) {
                            mode = BrowseMode.Popular
                            loadPage(activeSource, targetPage = 1, reset = true)
                        }
                    },
                    label = { Text("Populares") },
                )

                if (activeSource?.supportsLatest == true) {
                    FilterChip(
                        selected = mode == BrowseMode.Latest,
                        onClick = {
                            if (mode != BrowseMode.Latest) {
                                mode = BrowseMode.Latest
                                loadPage(activeSource, targetPage = 1, reset = true)
                            }
                        },
                        label = { Text("Recentes") },
                    )
                }

                FilterChip(
                    selected = mode == BrowseMode.Search,
                    onClick = { mode = BrowseMode.Search },
                    label = { Text("Busca") },
                )

                Spacer(modifier = Modifier.weight(1f))

                FilterChip(
                    selected = hideHentai,
                    onClick = { hideHentaiPref.set(!hideHentai) },
                    label = { Text("Sem Hentai") },
                )

                FilterChip(
                    selected = hideViolence,
                    onClick = { hideViolencePref.set(!hideViolence) },
                    label = { Text("Sem Violência") },
                )
            }

            if (mode == BrowseMode.Search) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = searchInput,
                        onValueChange = { searchInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Buscar nesta fonte...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchInput.isNotEmpty()) {
                                IconButton(onClick = { searchInput = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Limpar")
                                }
                            }
                        },
                    )
                    Button(
                        enabled = activeSource != null && !isLoading,
                        onClick = {
                            if (activeSource != null) {
                                activeQuery = searchInput.trim()
                                loadPage(activeSource, targetPage = 1, reset = true)
                            }
                        },
                    ) {
                        Text("Buscar")
                    }
                }
            }

            when {
                isLoading && items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                errorMessage != null && items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            if (activeSource != null) {
                                Button(onClick = { loadPage(activeSource, targetPage = 1, reset = true) }) {
                                    Text("Tentar novamente")
                                }
                            }
                        }
                    }
                }

                visibleItems.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (items.isEmpty()) {
                                "Nenhum resultado encontrado."
                            } else {
                                "Todos os resultados foram ocultados pelos filtros de conteúdo."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(150.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(visibleItems, key = { it.url }) { sManga ->
                                SourceMangaCard(
                                    manga = sManga,
                                    onClick = {
                                        scope.launch {
                                            try {
                                                val persisted = withContext(Dispatchers.IO) {
                                                    container.mangaRepository.getMangaByUrlAndSourceId(
                                                        url = sManga.url,
                                                        sourceId = sourceId,
                                                    ) ?: container.mangaRepository
                                                        .insertNetworkManga(listOf(sManga.toDomainManga(sourceId)))
                                                        .first()
                                                }
                                                onOpenManga(persisted.id)
                                            } catch (e: Exception) {
                                                onShowMessage(
                                                    "Erro ao abrir mangá: ${e.message ?: e::class.simpleName}",
                                                )
                                            }
                                        }
                                    },
                                )
                            }

                            if (hasNextPage && activeSource != null) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Button(
                                            enabled = !isLoading,
                                            onClick = {
                                                loadPage(activeSource, targetPage = page + 1, reset = false)
                                            },
                                        ) {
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
}

@Composable
private fun SourceMangaCard(
    manga: SManga,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val coverUrl = manga.thumbnail_url
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = manga.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Book,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC000000)),
                        ),
                    )
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Text(
                    text = manga.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
