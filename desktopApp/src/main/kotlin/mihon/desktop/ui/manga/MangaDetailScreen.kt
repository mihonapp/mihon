package mihon.desktop.ui.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.components.MangaBook3D
import mihon.desktop.ui.components.TintColors
import mihon.desktop.ui.components.glassPanel
import mihon.desktop.ui.components.rememberTintColors
import mihon.desktop.ui.components.tintedBackground
import mihon.desktop.ui.util.findCloudflareChallenge
import mihon.desktop.ui.util.mangaStatusLabel
import mihon.desktop.ui.util.syncMangaFromSource
import mihon.domain.discover.chapterGridPreference
import mihon.domain.discover.matchingSearch
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Clock

private val CHAPTER_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaDetailScreen(
    container: DesktopAppContainer,
    openedMangaId: Long,
    onBack: () -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenChapter: (Long, Long) -> Unit,
    onShowMessage: (String) -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    val selection = rememberVariantSelection(container, openedMangaId)
    val mangaId = selection.selected?.mangaId ?: openedMangaId
    val mangaFlow = remember(mangaId) { container.mangaRepository.getMangaByIdAsFlow(mangaId) }

    val manga by mangaFlow.collectAsState(initial = null)
    val loadedChapters by produceState<Pair<Long, List<Chapter>>?>(initialValue = null, key1 = mangaId) {
        container.chapterRepository.getChapterByMangaIdAsFlow(mangaId).collect { value = mangaId to it }
    }
    // The previous language's list stays loaded for a moment after switching.
    val ownChapters = loadedChapters?.takeIf { it.first == mangaId }?.second
    val chapters = remember(ownChapters, manga?.title) {
        ownChapters.orEmpty().map { it.forBrowsing(manga?.title.orEmpty()) }
    }

    val scope = rememberCoroutineScope()
    var isSyncing by remember { mutableStateOf(false) }

    fun refreshFromSource(target: Manga) {
        if (isSyncing) return
        scope.launch {
            isSyncing = true
            try {
                val result = syncMangaFromSource(container, target)
                onShowMessage(
                    if (result.addedChapters > 0) {
                        "Atualizado: +${result.addedChapters} capítulo(s) (${result.totalChapters} no total)"
                    } else {
                        "Atualizado (${result.totalChapters} capítulos)"
                    },
                )
            } catch (e: Exception) {
                val challenge = e.findCloudflareChallenge()
                if (challenge != null) {
                    onCloudflareChallenge(challenge.url) { refreshFromSource(target) }
                } else {
                    onShowMessage("Erro ao atualizar: ${e.message ?: e::class.simpleName}")
                }
            } finally {
                isSyncing = false
            }
        }
    }

    var isSearchingVariants by remember { mutableStateOf(false) }

    fun searchOtherLanguages(title: String) {
        scope.launch {
            isSearchingVariants = true
            try {
                val result = findOtherVariants(container, title, selection.variants)
                val failures = if (result.failedSources > 0) " (${result.failedSources} com erro)" else ""
                onShowMessage(
                    if (result.found > 0) {
                        "Encontrado em mais ${result.found} fonte(s)$failures"
                    } else {
                        "Nenhuma outra fonte tem este título$failures"
                    },
                )
            } finally {
                isSearchingVariants = false
            }
        }
    }

    // A source that was only found by search has no chapters until they are fetched.
    val needsChapters = selection.variants.size > 1 &&
        ownChapters?.isEmpty() == true &&
        mangaId !in selection.withoutChapters
    LaunchedEffect(mangaId, needsChapters) {
        if (!needsChapters) return@LaunchedEffect
        val target = container.mangaRepository.getMangaById(mangaId)
        isSyncing = true
        try {
            if (syncMangaFromSource(container, target).totalChapters == 0) {
                selection.markWithoutChapters(mangaId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val challenge = e.findCloudflareChallenge()
            if (challenge != null) {
                onCloudflareChallenge(challenge.url) { refreshFromSource(target) }
            } else {
                onShowMessage("Erro ao buscar capítulos: ${e.message ?: e::class.simpleName}")
                selection.markWithoutChapters(mangaId)
            }
        } finally {
            isSyncing = false
        }
    }

    val colors = rememberTintColors(manga?.thumbnailUrl)
    val listState = rememberLazyListState()
    val headerScrolledAway by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .tintedBackground(colors.tint),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 12.dp, end = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Voltar",
                )
            }
            if (headerScrolledAway) {
                Text(
                    text = manga?.title.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val currentManga = manga
        if (currentManga == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }

        val sortedChapters = remember(chapters) {
            chapters.sortedBy { it.sourceOrder }
        }
        val sortPref = remember(container) { chapterSortPreference(container.preferenceStore) }
        val chapterSort by sortPref.changes().collectAsState(initial = sortPref.get())
        val gridPref = remember(container) { chapterGridPreference(container.preferenceStore) }
        val showGrid by gridPref.changes().collectAsState(initial = gridPref.get())
        var chapterQuery by remember(openedMangaId) { mutableStateOf("") }
        val shownChapters = remember(chapters, chapterSort, chapterQuery) {
            chapters.matchingSearch(chapterQuery).sortedFor(chapterSort)
        }
        val lastChapterPref = remember(container, mangaId) {
            lastChapterPreference(container.preferenceStore, mangaId)
        }
        val lastChapterId by lastChapterPref.changes().collectAsState(initial = lastChapterPref.get())
        val targetChapterId = remember(sortedChapters, lastChapterId) {
            resolveScrollTargetChapterId(sortedChapters, lastChapterId)
        }
        val headerItemCount = remember(currentManga.description, currentManga.genre) {
            var count = 2 // header + chapters_header
            if (!currentManga.description.isNullOrBlank()) count++
            if (currentManga.genre.orEmpty().any { it.isNotBlank() }) count++
            count
        }
        var lastAutoScrolledTarget by remember(mangaId) { mutableStateOf<Long?>(null) }
        val chaptersHeaderIndex = headerItemCount - 1
        val toolbarIsStuck by remember(chaptersHeaderIndex) {
            derivedStateOf { listState.firstVisibleItemIndex >= chaptersHeaderIndex }
        }

        // Switching language empties the list for a moment, which would leave the reader back at the top.
        var returnToChapters by remember(openedMangaId) { mutableStateOf(false) }
        LaunchedEffect(mangaId, chapters.isNotEmpty()) {
            if (returnToChapters && chapters.isNotEmpty()) {
                listState.scrollToItem(chaptersHeaderIndex)
                returnToChapters = false
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val contentStartPadding = 72.dp
            val contentEndPadding = 72.dp
            val listWidth = maxWidth - contentStartPadding - contentEndPadding
            val columns = if (showGrid) {
                ((listWidth + CHAPTER_CELL_SPACING) / (CHAPTER_CELL_MIN_WIDTH + CHAPTER_CELL_SPACING))
                    .toInt()
                    .coerceAtLeast(1)
            } else {
                1
            }

            LaunchedEffect(sortedChapters.size, targetChapterId) {
                val targetId = targetChapterId ?: return@LaunchedEffect
                if (lastAutoScrolledTarget == targetId) return@LaunchedEffect
                val position = shownChapters.indexOfFirst { it.id == targetId }
                if (position >= 0) {
                    listState.scrollToItem(computeLazyColumnScrollIndex(headerItemCount, position / columns))
                    lastAutoScrolledTarget = targetId
                }
            }

            LaunchedEffect(chapterQuery) {
                if (chapterQuery.isNotEmpty()) listState.scrollToItem(chaptersHeaderIndex)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = contentStartPadding,
                    end = contentEndPadding,
                    top = 16.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "header") {
                    MangaHeaderSection(
                        manga = currentManga,
                        colors = colors,
                        isSyncing = isSyncing,
                        onToggleFavorite = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    container.mangaRepository.update(
                                        MangaUpdate(currentManga.id) {
                                            favoriteAt = if (currentManga.favorite) null else Clock.System.now()
                                        },
                                    )
                                }
                                onShowMessage(
                                    if (currentManga.favorite) {
                                        "Removido da biblioteca"
                                    } else {
                                        "Adicionado à biblioteca"
                                    },
                                )
                            }
                        },
                        onRefresh = { refreshFromSource(currentManga) },
                    )
                }

                if (!currentManga.description.isNullOrBlank()) {
                    item(key = "description") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Sinopse",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = currentManga.description.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

                val genres = currentManga.genre.orEmpty().filter { it.isNotBlank() }
                if (genres.isNotEmpty()) {
                    item(key = "genres") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            genres.forEach { genre ->
                                AssistChip(
                                    onClick = { onOpenGenre(genre) },
                                    label = { Text(genre) },
                                )
                            }
                        }
                    }
                }

                stickyHeader(key = "chapters_header") {
                    Column(
                        modifier = Modifier
                            .glassPanel()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val countLabel = if (chapterQuery.isBlank()) {
                                "${sortedChapters.size} capítulo(s)"
                            } else {
                                "${shownChapters.size} de ${sortedChapters.size} capítulo(s)"
                            }
                            Text(
                                text = countLabel,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val resumeChapter = sortedChapters.firstOrNull { it.id == targetChapterId }
                            if (resumeChapter != null) {
                                Button(
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accent,
                                        contentColor = colors.onAccent,
                                    ),
                                    onClick = {
                                        lastChapterPref.set(resumeChapter.id)
                                        onOpenChapter(currentManga.id, resumeChapter.id)
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Continuar: ${resumeChapter.name}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        LanguageBar(
                            selection = selection,
                            shownMangaId = mangaId,
                            onSelect = { variant ->
                                returnToChapters = toolbarIsStuck
                                selection.select(variant)
                            },
                            isSearching = isSearchingVariants,
                            onSearchOtherLanguages = { searchOtherLanguages(currentManga.title) },
                        )
                        if (sortedChapters.isNotEmpty()) {
                            ChapterToolbar(
                                query = chapterQuery,
                                onQueryChange = { chapterQuery = it },
                                sort = chapterSort,
                                onSortChange = { sortPref.set(it) },
                                grid = showGrid,
                                onGridChange = { gridPref.set(it) },
                            )
                        }
                    }
                }

                fun openChapter(chapter: Chapter) {
                    lastChapterPref.set(chapter.id)
                    onOpenChapter(currentManga.id, chapter.id)
                }

                fun toggleRead(chapter: Chapter) {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            container.updateChapter.await(
                                ChapterUpdate(chapter.id) {
                                    read = !chapter.read
                                },
                            )
                        }
                    }
                }

                if (sortedChapters.isEmpty()) {
                    item(key = "empty_chapters") {
                        Text(
                            text = if (isSyncing) {
                                "Buscando capítulos..."
                            } else {
                                "Nenhum capítulo carregado. Clique em \"Atualizar da Fonte\" para buscar capítulos."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else if (shownChapters.isEmpty()) {
                    item(key = "no_chapter_matches") {
                        Text(
                            text = "Nenhum capítulo encontrado para \"${chapterQuery.trim()}\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else if (showGrid) {
                    items(shownChapters.chunked(columns), key = { row -> row.first().id }) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(CHAPTER_CELL_SPACING)) {
                            row.forEach { chapter ->
                                ChapterCell(
                                    chapter = chapter,
                                    isLastReadTarget = chapter.id == targetChapterId,
                                    onClick = { openChapter(chapter) },
                                    onToggleRead = { toggleRead(chapter) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(shownChapters, key = { it.id }) { chapter ->
                        ChapterRow(
                            chapter = chapter,
                            isLastReadTarget = chapter.id == targetChapterId,
                            onClick = { openChapter(chapter) },
                            onToggleRead = { toggleRead(chapter) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }

            if (sortedChapters.isNotEmpty()) {
                val totalChapterRows = if (showGrid) {
                    (shownChapters.size + columns - 1) / columns
                } else {
                    shownChapters.size
                }
                val jumpVisibility by remember(
                    shownChapters.size,
                    headerItemCount,
                    chaptersHeaderIndex,
                ) {
                    derivedStateOf {
                        val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
                        val effectiveFirstIndex = resolveCurrentScrollIndex(
                            visibleIndices = visibleIndices,
                            stickyHeaderIndex = chaptersHeaderIndex,
                            fallbackIndex = listState.firstVisibleItemIndex,
                        )
                        chapterJumpVisibility(
                            hasChapters = shownChapters.isNotEmpty(),
                            firstVisibleItemIndex = effectiveFirstIndex,
                            firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                            firstChapterItemIndex = headerItemCount,
                            canScrollForward = listState.canScrollForward,
                        )
                    }
                }
                val lastChapterItemIndex = (headerItemCount + totalChapterRows - 1)
                    .coerceAtLeast(chaptersHeaderIndex)

                ChapterJumpControls(
                    canJumpToStart = jumpVisibility.showJumpToStart,
                    onJumpToStart = {
                        scope.launch {
                            listState.fastScrollToItem(
                                targetIndex = chaptersHeaderIndex,
                                stickyHeaderIndex = chaptersHeaderIndex,
                            )
                        }
                    },
                    canJumpToEnd = jumpVisibility.showJumpToEnd,
                    onJumpToEnd = {
                        scope.launch {
                            listState.fastScrollToItem(
                                targetIndex = lastChapterItemIndex,
                                stickyHeaderIndex = chaptersHeaderIndex,
                            )
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 20.dp, bottom = 20.dp),
                )
            }

            DesktopVerticalScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(end = 4.dp),
            )
        }
    }
}

@Composable
private fun MangaHeaderSection(
    manga: Manga,
    colors: TintColors,
    isSyncing: Boolean,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.Top,
    ) {
        MangaBook3D(
            title = manga.title,
            coverUrl = manga.thumbnailUrl,
            tintColors = colors,
            modifier = Modifier
                .width(236.dp)
                .aspectRatio(2f / 3f),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.displayMedium,
            )

            val metadataLines = buildList {
                manga.author?.takeIf { it.isNotBlank() }?.let { add("Autor: $it") }
                manga.artist?.takeIf { it.isNotBlank() && it != manga.author }?.let { add("Artista: $it") }
                add("Status: ${mangaStatusLabel(manga.status)}")
            }
            metadataLines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onToggleFavorite,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                ) {
                    Icon(
                        imageVector = if (manga.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (manga.favorite) "Na Biblioteca" else "Adicionar à Biblioteca")
                }

                FilledTonalButton(
                    onClick = onRefresh,
                    enabled = !isSyncing,
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isSyncing) "Atualizando..." else "Atualizar da Fonte")
                }
            }
        }
    }
}

@Composable
private fun ChapterRow(
    chapter: Chapter,
    isLastReadTarget: Boolean,
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
) {
    val contentAlpha = if (chapter.read) 0.55f else 1f
    val subtitle = buildList {
        if (isLastReadTarget) {
            add("Último aberto")
        }
        chapter.dateUpload?.let { uploadInstant ->
            val formatted = Instant.ofEpochMilli(uploadInstant.toEpochMilliseconds())
                .atZone(ZoneId.systemDefault())
                .format(CHAPTER_DATE_FORMATTER)
            add(formatted)
        }
        if (!chapter.read && chapter.lastPageRead > 0) {
            add("Pág. ${chapter.lastPageRead + 1}")
        }
        chapter.scanlator?.takeIf { it.isNotBlank() }?.let { add(it) }
    }.joinToString(" • ")

    val rowModifier = if (isLastReadTarget) {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp)
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(contentAlpha),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = chapter.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        IconButton(onClick = onToggleRead) {
            Icon(
                imageVector = if (chapter.read) {
                    Icons.Default.CheckCircle
                } else {
                    Icons.Default.RadioButtonUnchecked
                },
                contentDescription = if (chapter.read) "Marcar como não lido" else "Marcar como lido",
                tint = if (chapter.read) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
