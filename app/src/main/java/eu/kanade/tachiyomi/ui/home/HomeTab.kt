package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.kybio.CoverCard
import eu.kanade.presentation.kybio.CoverImage
import eu.kanade.presentation.kybio.CoverPlaceholder
import eu.kanade.presentation.kybio.CoverShape
import eu.kanade.presentation.kybio.FavoriteGenresDialog
import eu.kanade.presentation.kybio.GenreChips
import eu.kanade.presentation.kybio.SearchPill
import eu.kanade.presentation.kybio.TintColors
import eu.kanade.presentation.kybio.rememberTintColors
import eu.kanade.presentation.kybio.tintedBackground
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.domain.discover.ContentFilterConfig
import mihon.domain.discover.HomeItem
import mihon.domain.discover.RecommendationReason
import mihon.domain.discover.RecommendationSeeds
import mihon.domain.discover.RecommendationTarget
import mihon.domain.discover.mergeGenres
import mihon.domain.discover.mergeHomeItems
import mihon.domain.discover.resolveResumeChapter
import mihon.domain.discover.seedTitles
import mihon.domain.discover.topGenres
import mihon.domain.discover.visibleRecommendations
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.core.common.i18n.stringResource as contextStringResource

private const val SHELF_LIMIT = 30
private const val RECENT_SEEDS = 2
private const val GENRE_ROWS = 4
private const val GENRE_CHIPS = 16
private const val PLACEHOLDER_COUNT = 8
private val SCREEN_PADDING = 20.dp
private val COVER_WIDTH = 120.dp

/** The desktop app's home: pick up the manga in the spotlight, browse the shelf and get suggestions. */
@Composable
fun HomeTab(onBrowse: () -> Unit) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel = metroViewModel<HomeViewModel>()

    val history by viewModel.history.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    val allSources by viewModel.sources.collectAsStateWithLifecycle()
    val recommendationRows by viewModel.recommendations.rows.collectAsStateWithLifecycle()
    val languagePriority by viewModel.languagePriorityPreference.collectAsState()
    val hideHentai by viewModel.hideHentaiPreference.collectAsState()
    val hideViolence by viewModel.hideViolencePreference.collectAsState()
    val favoriteGenres by viewModel.favoriteGenresPreference.collectAsState()
    val contentFilter = ContentFilterConfig(hideHentai = hideHentai, hideViolence = hideViolence)

    val covers: Map<Long, MangaCover> = remember(history, library) {
        buildMap {
            library.orEmpty().forEach { put(it.id, it.manga.asMangaCover()) }
            history.orEmpty().forEach { put(it.mangaId, it.coverData) }
        }
    }
    val shelf = mergeHomeItems(
        recentlyRead = history.orEmpty().map { HomeItem(it.mangaId, it.title, it.coverData.url) },
        library = library.orEmpty().map { HomeItem(it.id, it.manga.title, it.manga.thumbnailUrl) },
        limit = SHELF_LIMIT,
    )
    var selectedMangaId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = shelf.firstOrNull { it.mangaId == selectedMangaId } ?: shelf.firstOrNull()
    val colors = rememberTintColors(selected?.let { covers[it.mangaId] })
    val libraryManga = library.orEmpty().map { it.manga }
    val libraryGenres = topGenres(libraryManga, GENRE_CHIPS)
    var isEditingFavorites by remember { mutableStateOf(false) }

    val currentHistory = history
    if (currentHistory != null && library != null) {
        val seeds = RecommendationSeeds(
            recentTitles = seedTitles(currentHistory.map { it.title }, RECENT_SEEDS),
            genres = mergeGenres(favoriteGenres, libraryGenres, GENRE_ROWS),
            sources = browsableSources(allSources, languagePriority, contentFilter),
            contentFilter = contentFilter,
        )
        LaunchedEffect(seeds) { viewModel.recommendations.load(seeds) }
    }

    fun openManga(mangaId: Long) = navigator.push(MangaRoute(mangaId))
    fun globalSearch(query: String) = navigator.push(GlobalSearchRoute(query))
    fun openRecommendation(target: RecommendationTarget) {
        when (target) {
            is RecommendationTarget.Search -> globalSearch(target.query)
            is RecommendationTarget.Source -> scope.launch {
                try {
                    openManga(viewModel.saveSourceManga(target.sourceId, target.manga))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val reason = e.message ?: e::class.simpleName.orEmpty()
                    context.toast(context.contextStringResource(MR.strings.home_open_failed, reason))
                }
            }
        }
    }

    if (isEditingFavorites) {
        FavoriteGenresDialog(
            favorites = favoriteGenres,
            suggestions = libraryGenres,
            onChange = viewModel.favoriteGenresPreference::set,
            onDismiss = { isEditingFavorites = false },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .tintedBackground(colors.tint)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        HomeTopBar(onSearch = ::globalSearch)

        val isLoaded = history != null && library != null
        if (selected == null) {
            if (isLoaded) EmptyHome(onBrowse)
            return@Column
        }

        val heroHistory = history.orEmpty().firstOrNull { it.mangaId == selected.mangaId }
        val chapters by produceState(initialValue = emptyList<Chapter>(), selected.mangaId) {
            value = emptyList()
            viewModel.chapters(selected.mangaId).collect { value = it }
        }
        HomeHero(
            title = selected.title,
            coverModel = covers[selected.mangaId],
            chapters = chapters,
            lastReadChapterId = heroHistory?.chapterId,
            colors = colors,
            onOpenManga = { openManga(selected.mangaId) },
            onOpenChapter = { chapterId ->
                context.startActivity(ReaderActivity.newIntent(context, selected.mangaId, chapterId))
            },
        )

        CoverShelf(title = stringResource(MR.strings.home_shelf)) {
            items(shelf, key = { it.mangaId }) { item ->
                val isSelected = item.mangaId == selected.mangaId
                CoverCard(
                    title = item.title,
                    coverModel = covers[item.mangaId],
                    highlight = colors.accent.takeIf { isSelected },
                    // A second tap on the highlighted cover opens it.
                    onClick = { if (isSelected) openManga(item.mangaId) else selectedMangaId = item.mangaId },
                    modifier = Modifier.width(COVER_WIDTH),
                )
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = SCREEN_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = stringResource(MR.strings.home_explore_genres), style = MaterialTheme.typography.titleLarge)
            GenreChips(
                genres = mergeGenres(favoriteGenres, libraryGenres, GENRE_CHIPS),
                favorites = favoriteGenres,
                onOpenGenre = ::globalSearch,
                onEditFavorites = { isEditingFavorites = true },
            )
        }

        recommendationRows.forEach { row ->
            val visibleItems = row.items?.let { visibleRecommendations(it, libraryManga, contentFilter) }
            if (visibleItems?.isEmpty() == true) return@forEach

            CoverShelf(title = row.reason.title()) {
                if (visibleItems == null) {
                    items(PLACEHOLDER_COUNT) { CoverPlaceholder(Modifier.width(COVER_WIDTH)) }
                } else {
                    items(visibleItems, key = { it.title }) { item ->
                        CoverCard(
                            title = item.title,
                            coverModel = item.coverUrl?.takeIf { it.isNotBlank() },
                            onClick = { openRecommendation(item.target) },
                            modifier = Modifier.width(COVER_WIDTH),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationReason.title(): String {
    return when (this) {
        RecommendationReason.Trending -> stringResource(MR.strings.home_row_trending)
        is RecommendationReason.BecauseYouRead -> stringResource(MR.strings.home_row_because_you_read, title)
        is RecommendationReason.MoreOfGenre -> stringResource(MR.strings.home_row_more_of_genre, genre)
        is RecommendationReason.PopularIn -> stringResource(MR.strings.home_row_popular_in, sourceName)
    }
}

@Composable
private fun HomeTopBar(onSearch: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp)
            .padding(horizontal = SCREEN_PADDING),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "m.", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.weight(1f))
        SearchPill(
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(MR.strings.home_search_placeholder),
            onSubmit = { if (query.isNotBlank()) onSearch(query.trim()) },
            modifier = Modifier.width(220.dp),
        )
    }
}

/** Covers that scroll sideways with the finger and settle on a cover's edge. */
@Composable
private fun CoverShelf(title: String, content: LazyListScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = SCREEN_PADDING),
        )
        val rowState = rememberLazyListState()
        LazyRow(
            state = rowState,
            flingBehavior = rememberSnapFlingBehavior(rowState, SnapPosition.Start),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = SCREEN_PADDING),
            content = content,
        )
    }
}

@Composable
private fun HomeHero(
    title: String,
    coverModel: Any?,
    chapters: List<Chapter>,
    lastReadChapterId: Long?,
    colors: TintColors,
    onOpenManga: () -> Unit,
    onOpenChapter: (Long) -> Unit,
) {
    val resumeChapter = resolveResumeChapter(chapters, lastReadChapterId)
    val readCount = chapters.count { it.read }
    val unreadCount = chapters.size - readCount
    val hasStarted = lastReadChapterId != null || readCount > 0

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 250.dp)
                .padding(horizontal = SCREEN_PADDING),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(if (hasStarted) MR.strings.home_pick_up else MR.strings.home_start),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp, lineHeight = 40.sp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (resumeChapter != null) {
                    val details = listOfNotNull(
                        resumeChapter.name,
                        stringResource(MR.strings.home_page_number, resumeChapter.lastPageRead + 1).takeIf {
                            !resumeChapter.read && resumeChapter.lastPageRead > 0
                        },
                        if (unreadCount == 0) {
                            stringResource(MR.strings.home_all_read)
                        } else {
                            pluralStringResource(MR.plurals.home_unread_chapters, unreadCount, unreadCount)
                        },
                    )
                    Text(text = details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(
                        progress = { readCount.toFloat() / chapters.size },
                        color = colors.accent,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    )
                }
            }

            // The tilted cover with a deep shadow gives the spotlight its 3D look, as on desktop.
            CoverImage(
                coverModel = coverModel,
                contentDescription = title,
                modifier = Modifier
                    .padding(start = 4.dp, end = 8.dp)
                    .width(130.dp)
                    .height(195.dp)
                    .rotate(5f)
                    .shadow(24.dp, CoverShape),
            )
        }

        Row(
            modifier = Modifier.padding(horizontal = SCREEN_PADDING),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (resumeChapter != null) {
                Button(
                    onClick = { onOpenChapter(resumeChapter.id) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text(
                        stringResource(
                            if (hasStarted) MR.strings.home_action_continue else MR.strings.home_action_start,
                        ),
                    )
                }
            }
            OutlinedButton(
                onClick = onOpenManga,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.height(48.dp),
            ) {
                Text(stringResource(MR.strings.home_action_details))
            }
        }
    }
}

@Composable
private fun EmptyHome(onBrowse: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 160.dp, start = SCREEN_PADDING, end = SCREEN_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = stringResource(MR.strings.home_empty_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                text = stringResource(MR.strings.home_empty_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onBrowse) {
                Text(stringResource(MR.strings.home_explore_sources))
            }
        }
    }
}
