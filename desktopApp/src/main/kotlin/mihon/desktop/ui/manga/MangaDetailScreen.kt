package mihon.desktop.ui.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.util.findCloudflareChallenge
import mihon.desktop.ui.util.mangaStatusLabel
import mihon.desktop.ui.util.syncMangaFromSource
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Clock

private val CHAPTER_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MangaDetailScreen(
    container: DesktopAppContainer,
    mangaId: Long,
    onBack: () -> Unit,
    onOpenChapter: (Long, Long) -> Unit,
    onShowMessage: (String) -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    val mangaFlow = remember(mangaId) { container.mangaRepository.getMangaByIdAsFlow(mangaId) }

    val manga by mangaFlow.collectAsState(initial = null)
    val chapters by produceState<List<Chapter>>(initialValue = emptyList(), key1 = mangaId) {
        container.chapterRepository.getChapterByMangaIdAsFlow(mangaId).collect { value = it }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = manga?.title ?: "Detalhes",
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
        val currentManga = manga
        if (currentManga == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val sortedChapters = remember(chapters) {
            chapters.sortedBy { it.sourceOrder }
        }
        val listState = rememberLazyListState()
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

        LaunchedEffect(sortedChapters.size, targetChapterId) {
            val targetId = targetChapterId ?: return@LaunchedEffect
            if (sortedChapters.isEmpty() || lastAutoScrolledTarget == targetId) return@LaunchedEffect
            val idx = sortedChapters.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                listState.scrollToItem(computeLazyColumnScrollIndex(headerItemCount, idx))
                lastAutoScrolledTarget = targetId
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "header") {
                    MangaHeaderSection(
                        manga = currentManga,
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
                                    onClick = {},
                                    label = { Text(genre) },
                                )
                            }
                        }
                    }
                }

                item(key = "chapters_header") {
                    Column {
                        Spacer(modifier = Modifier.height(4.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${sortedChapters.size} capítulo(s)",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val resumeChapter = sortedChapters.firstOrNull { it.id == targetChapterId }
                            if (resumeChapter != null) {
                                FilledTonalButton(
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
                    }
                }

                if (sortedChapters.isEmpty()) {
                    item(key = "empty_chapters") {
                        Text(
                            text = "Nenhum capítulo carregado. Clique em \"Atualizar da Fonte\" para buscar capítulos.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    items(sortedChapters, key = { it.id }) { chapter ->
                        ChapterRow(
                            chapter = chapter,
                            isLastReadTarget = chapter.id == targetChapterId,
                            onClick = {
                                lastChapterPref.set(chapter.id)
                                onOpenChapter(currentManga.id, chapter.id)
                            },
                            onToggleRead = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        container.updateChapter.await(
                                            ChapterUpdate(chapter.id) {
                                                read = !chapter.read
                                            },
                                        )
                                    }
                                }
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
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
    isSyncing: Boolean,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .width(156.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            val coverUrl = manga.thumbnailUrl
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = manga.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Book,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.headlineSmall,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onToggleFavorite) {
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
