package mihon.desktop.ui.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.CatalogueSource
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
import mihon.desktop.ui.components.CoverCard
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.language.MangaGroup
import mihon.desktop.ui.language.MangaRef
import mihon.desktop.ui.language.MangaVariantLinks
import mihon.desktop.ui.language.SourceHit
import mihon.desktop.ui.language.groupByTitle
import mihon.desktop.ui.language.languagePriorityPreference
import mihon.desktop.ui.language.sortedByLanguage
import mihon.desktop.ui.util.ContentFilterConfig
import mihon.desktop.ui.util.findCloudflareChallenge
import mihon.desktop.ui.util.foldedForSearch
import mihon.desktop.ui.util.hideHentaiPreference
import mihon.desktop.ui.util.hideViolencePreference
import mihon.desktop.ui.util.saveNetworkManga
import mihon.desktop.ui.util.searchFilters
import tachiyomi.source.local.LocalSource

private sealed interface SourceSearchState {
    data object Loading : SourceSearchState
    data class Success(val mangas: List<SManga>) : SourceSearchState
    data class Error(val message: String, val cloudflareUrl: String?) : SourceSearchState
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalSearchScreen(
    container: DesktopAppContainer,
    initialQuery: String,
    onBack: () -> Unit,
    onOpenManga: (Long) -> Unit,
    onOpenSource: (Long) -> Unit,
    onBrowseRepositories: () -> Unit,
    onShowMessage: (String) -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    val allSources by container.sourceManager.sources.collectAsState(initial = emptyList())
    val priorityPref = remember(container) { languagePriorityPreference(container.preferenceStore) }
    val languagePriority by priorityPref.changes().collectAsState(initial = priorityPref.get())
    val searchableSources = remember(allSources, languagePriority) {
        allSources.filterIsInstance<CatalogueSource>()
            .sortedByLanguage(languagePriority) { it.lang }
            .sortedBy { it.id == LocalSource.ID }
    }

    var queryInput by remember(initialQuery) { mutableStateOf(initialQuery) }
    var activeQuery by remember(initialQuery) { mutableStateOf(initialQuery.trim()) }
    var searchNonce by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateMapOf<Long, SourceSearchState>() }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val libraryFlow = remember(container) { container.getLibraryManga.subscribe() }
    val library by libraryFlow.collectAsState(initial = emptyList())
    val libraryMatches = remember(library, activeQuery) {
        val foldedQuery = activeQuery.foldedForSearch()
        if (foldedQuery.isEmpty()) {
            emptyList()
        } else {
            library.map { it.manga }.filter { it.title.foldedForSearch().contains(foldedQuery) }
        }
    }

    val hideHentaiPref = remember(container) { hideHentaiPreference(container.preferenceStore) }
    val hideViolencePref = remember(container) { hideViolencePreference(container.preferenceStore) }
    val hideHentai by hideHentaiPref.changes().collectAsState(initial = hideHentaiPref.get())
    val hideViolence by hideViolencePref.changes().collectAsState(initial = hideViolencePref.get())
    val contentFilter = remember(hideHentai, hideViolence) {
        ContentFilterConfig(hideHentai = hideHentai, hideViolence = hideViolence)
    }

    fun triggerSearch(newQuery: String) {
        val trimmed = newQuery.trim()
        if (trimmed.isEmpty()) return
        activeQuery = trimmed
        searchNonce++
    }

    LaunchedEffect(activeQuery, searchableSources, searchNonce) {
        results.clear()
        if (activeQuery.isBlank() || searchableSources.isEmpty()) return@LaunchedEffect

        searchableSources.forEach { source ->
            results[source.id] = SourceSearchState.Loading
        }

        val semaphore = Semaphore(4)
        withContext(Dispatchers.IO) {
            searchableSources.map { source ->
                async {
                    semaphore.withPermit {
                        val state = searchSource(source, activeQuery, contentFilter)
                        withContext(Dispatchers.Main) {
                            results[source.id] = state
                        }
                    }
                }
            }.awaitAll()
        }
    }

    val allFinished = searchableSources.isNotEmpty() && searchableSources.all { source ->
        val state = results[source.id]
        state != null && state !is SourceSearchState.Loading
    }
    val visibleHits = searchableSources.associate { source ->
        val mangas = (results[source.id] as? SourceSearchState.Success)?.mangas.orEmpty()
        source.id to mangas.filterNot { manga ->
            contentFilter.shouldHideManga(
                title = manga.title,
                genre = manga.genre,
                description = manga.description,
            )
        }
    }
    val groups = groupByTitle(
        hits = searchableSources.flatMap { source ->
            visibleHits[source.id].orEmpty().map { SourceHit(source.id, source.lang, it) }
        },
        priority = languagePriority,
    )

    fun openGroup(group: MangaGroup) {
        scope.launch {
            try {
                val saved = group.entries.map { hit ->
                    saveNetworkManga(container, hit.sourceId, hit.manga)
                }
                MangaVariantLinks(container.preferenceStore)
                    .link(saved.map { MangaRef(it.source, it.url) })
                onOpenManga(saved.first().id)
            } catch (e: Exception) {
                onShowMessage("Erro ao abrir mangá: ${e.message ?: e::class.simpleName}")
            }
        }
    }

    fun retrySource(source: CatalogueSource) {
        scope.launch {
            results[source.id] = SourceSearchState.Loading
            results[source.id] = withContext(Dispatchers.IO) {
                searchSource(source, activeQuery, contentFilter)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
            }

            OutlinedTextField(
                value = queryInput,
                onValueChange = { queryInput = it },
                singleLine = true,
                placeholder = { Text("Buscar mangá em todas as fontes...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp &&
                            (event.key == Key.Enter || event.key == Key.NumPadEnter)
                        ) {
                            triggerSearch(queryInput)
                            true
                        } else {
                            false
                        }
                    },
            )

            Button(
                enabled = queryInput.isNotBlank(),
                onClick = { triggerSearch(queryInput) },
            ) {
                Text("Buscar")
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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

        if (searchableSources.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Nenhuma fonte instalada para pesquisar.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onBrowseRepositories) {
                        Icon(Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pesquisar extensões nos repositórios")
                    }
                }
            }
            return
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (libraryMatches.isNotEmpty()) {
                    item(key = "library_header", span = { GridItemSpan(maxLineSpan) }) {
                        SectionTitle("Na sua biblioteca")
                    }
                    items(libraryMatches, key = { "library:${it.id}" }) { manga ->
                        CoverCard(
                            title = manga.title,
                            coverUrl = manga.thumbnailUrl,
                            onClick = { onOpenManga(manga.id) },
                        )
                    }
                }

                item(key = "sources_header", span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SectionTitle("Nas fontes")
                        if (!allFinished) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }

                if (allFinished && groups.isEmpty()) {
                    item(key = "no_global_results", span = { GridItemSpan(maxLineSpan) }) {
                        NoResultsCard(query = activeQuery, onBrowseRepositories = onBrowseRepositories)
                    }
                }

                items(groups, key = { group -> group.entries.first().run { "$sourceId:${manga.url}" } }) { group ->
                    val preferred = group.entries.first()
                    CoverCard(
                        title = preferred.manga.title,
                        coverUrl = preferred.manga.thumbnail_url,
                        badge = group.entries.map { it.lang.uppercase() }.distinct().joinToString(" · "),
                        onClick = { openGroup(group) },
                    )
                }

                item(key = "searched_sources_header", span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle("Fontes pesquisadas", modifier = Modifier.padding(top = 12.dp))
                }

                item(key = "sources", span = { GridItemSpan(maxLineSpan) }) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        searchableSources.forEach { source ->
                            val found = when (results[source.id]) {
                                is SourceSearchState.Success -> visibleHits[source.id].orEmpty().size.toString()
                                is SourceSearchState.Error -> "erro"
                                else -> "…"
                            }
                            AssistChip(
                                onClick = { onOpenSource(source.id) },
                                label = { Text("${source.name} (${source.lang.uppercase()}): $found") },
                            )
                        }
                    }
                }

                searchableSources.forEach { source ->
                    val error = results[source.id] as? SourceSearchState.Error ?: return@forEach
                    item(key = "error_${source.id}", span = { GridItemSpan(maxLineSpan) }) {
                        SourceErrorRow(
                            message = "${source.name}: ${error.message}",
                            cloudflareUrl = error.cloudflareUrl,
                            onRetry = { retrySource(source) },
                            onSolveCloudflare = { url -> onCloudflareChallenge(url) { searchNonce++ } },
                        )
                    }
                }

                if (allFinished && groups.isNotEmpty()) {
                    item(key = "more_repos_footer", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            OutlinedButton(onClick = onBrowseRepositories) {
                                Icon(
                                    imageVector = Icons.Default.Extension,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Não encontrou? Pesquisar extensões nos repositórios")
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

private suspend fun searchSource(
    source: CatalogueSource,
    query: String,
    contentFilter: ContentFilterConfig,
): SourceSearchState {
    return try {
        val filters = source.searchFilters(contentFilter)
        SourceSearchState.Success(source.getSearchManga(1, query, filters).mangas)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        val challenge = e.findCloudflareChallenge()
        SourceSearchState.Error(
            message = challenge?.let { "Bloqueado pelo Cloudflare" }
                ?: (e.message ?: e::class.simpleName ?: "Erro desconhecido"),
            cloudflareUrl = challenge?.url,
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = MaterialTheme.typography.titleLarge, modifier = modifier)
}

@Composable
private fun NoResultsCard(query: String, onBrowseRepositories: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Nenhum resultado para \"$query\" nas fontes instaladas",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "Você pode instalar novas extensões diretamente dos seus repositórios.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(onClick = onBrowseRepositories) {
                Icon(
                    imageVector = Icons.Default.Extension,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Pesquisar nos repositórios")
            }
        }
    }
}

@Composable
private fun SourceErrorRow(
    message: String,
    cloudflareUrl: String?,
    onRetry: () -> Unit,
    onSolveCloudflare: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        if (cloudflareUrl != null) {
            FilledTonalButton(onClick = { onSolveCloudflare(cloudflareUrl) }) {
                Text("Cloudflare")
            }
        } else {
            OutlinedButton(onClick = onRetry) {
                Text("Tentar novamente")
            }
        }
    }
}
