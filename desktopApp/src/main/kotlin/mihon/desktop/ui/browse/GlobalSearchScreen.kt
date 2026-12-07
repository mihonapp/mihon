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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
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
import tachiyomi.source.local.LocalSource

private sealed interface SourceSearchState {
    data object Loading : SourceSearchState
    data class Success(val mangas: List<SManga>) : SourceSearchState
    data class Error(val message: String, val cloudflareUrl: String?) : SourceSearchState
}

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
    val searchableSources = remember(allSources) {
        allSources.filterIsInstance<CatalogueSource>()
            .sortedBy { it.id == LocalSource.ID }
    }

    var queryInput by remember(initialQuery) { mutableStateOf(initialQuery) }
    var activeQuery by remember(initialQuery) { mutableStateOf(initialQuery.trim()) }
    var searchNonce by remember { mutableIntStateOf(0) }
    val results = remember { mutableStateMapOf<Long, SourceSearchState>() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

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
                        val state = try {
                            val filters = source.getFilterList()
                            contentFilter.applyToFilterList(filters)
                            val page = source.getSearchManga(1, activeQuery, filters)
                            SourceSearchState.Success(page.mangas)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            val cf = e.findCloudflareChallenge()
                            SourceSearchState.Error(
                                message = cf?.let { "Bloqueado pelo Cloudflare" }
                                    ?: (e.message ?: e::class.simpleName ?: "Erro desconhecido"),
                                cloudflareUrl = cf?.url,
                            )
                        }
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
    val totalMatches = searchableSources.sumOf { source ->
        val mangas = (results[source.id] as? SourceSearchState.Success)?.mangas.orEmpty()
        mangas.count { manga ->
            !contentFilter.shouldHideManga(
                title = manga.title,
                genre = manga.genre,
                description = manga.description,
            )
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
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (allFinished && totalMatches == 0) {
                    item(key = "no_global_results") {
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
                                        text = "Nenhum resultado para \"$activeQuery\" nas fontes instaladas",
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
                }

                items(searchableSources, key = { it.id }) { source ->
                    val rawState = results[source.id] ?: SourceSearchState.Loading
                    val filteredState = when (rawState) {
                        is SourceSearchState.Success -> SourceSearchState.Success(
                            rawState.mangas.filterNot { manga ->
                                contentFilter.shouldHideManga(
                                    title = manga.title,
                                    genre = manga.genre,
                                    description = manga.description,
                                )
                            },
                        )

                        else -> rawState
                    }
                    GlobalSearchSourceSection(
                        source = source,
                        state = filteredState,
                        onOpenSource = { onOpenSource(source.id) },
                        onSelectManga = { sManga ->
                            scope.launch {
                                try {
                                    val mangaId = withContext(Dispatchers.IO) {
                                        val existing = container.mangaRepository.getMangaByUrlAndSourceId(
                                            url = sManga.url,
                                            sourceId = source.id,
                                        )
                                        if (existing != null) {
                                            existing.id
                                        } else {
                                            container.mangaRepository.insertNetworkManga(
                                                listOf(sManga.toDomainManga(source.id)),
                                            ).first().id
                                        }
                                    }
                                    onOpenManga(mangaId)
                                } catch (e: Exception) {
                                    onShowMessage("Erro ao abrir mangá: ${e.message ?: e::class.simpleName}")
                                }
                            }
                        },
                        onRetrySource = {
                            scope.launch {
                                results[source.id] = SourceSearchState.Loading
                                val updated = withContext(Dispatchers.IO) {
                                    try {
                                        SourceSearchState.Success(
                                            source.getSearchManga(1, activeQuery, FilterList()).mangas,
                                        )
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Throwable) {
                                        val cf = e.findCloudflareChallenge()
                                        SourceSearchState.Error(
                                            message = cf?.let { "Bloqueado pelo Cloudflare" }
                                                ?: (e.message ?: e::class.simpleName ?: "Erro"),
                                            cloudflareUrl = cf?.url,
                                        )
                                    }
                                }
                                results[source.id] = updated
                            }
                        },
                        onSolveCloudflare = { url ->
                            onCloudflareChallenge(url) {
                                searchNonce++
                            }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }

                if (allFinished && totalMatches > 0) {
                    item(key = "more_repos_footer") {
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
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun GlobalSearchSourceSection(
    source: CatalogueSource,
    state: SourceSearchState,
    onOpenSource: () -> Unit,
    onSelectManga: (SManga) -> Unit,
    onRetrySource: () -> Unit,
    onSolveCloudflare: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (source.lang.isNotBlank()) {
                    Text(
                        text = source.lang.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            TextButton(onClick = onOpenSource) {
                Text("Abrir fonte")
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        when (state) {
            is SourceSearchState.Loading -> {
                Row(
                    modifier = Modifier.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Pesquisando...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is SourceSearchState.Error -> {
                Row(
                    modifier = Modifier.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.cloudflareUrl != null) {
                        FilledTonalButton(onClick = { onSolveCloudflare(state.cloudflareUrl) }) {
                            Text("Cloudflare")
                        }
                    } else {
                        OutlinedButton(onClick = onRetrySource) {
                            Text("Tentar novamente")
                        }
                    }
                }
            }

            is SourceSearchState.Success -> {
                if (state.mangas.isEmpty()) {
                    Text(
                        text = "Nenhum resultado encontrado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = state.mangas,
                            key = { "${source.id}:${it.url}" },
                        ) { manga ->
                            GlobalSearchMangaCard(
                                manga = manga,
                                onClick = { onSelectManga(manga) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobalSearchMangaCard(
    manga: SManga,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            AsyncImage(
                model = manga.thumbnail_url,
                contentDescription = manga.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            text = manga.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(34.dp),
        )
    }
}
