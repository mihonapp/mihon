package eu.kanade.presentation.library.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import eu.kanade.tachiyomi.ui.library.LibraryItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.MangaCover

@Composable
internal fun LibraryCompactGrid(
    items: List<LibraryItem>,
    showTitle: Boolean,
    columns: Int,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    canDrag: Boolean,
    onDragStateChanged: (Boolean) -> Unit,
    onReorder: (List<Long>) -> Unit,
    onClick: (LibraryManga) -> Unit,
    onLongClick: (LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
) {
    val lazyGridState = rememberLazyGridState()
    val dragState = rememberLibraryDragState(items, selection, onLongClick, onReorder, onDragStateChanged)
    val reorderableState = rememberReorderableLazyGridState(lazyGridState, contentPadding) { from, to ->
        dragState.move(from.key, to.key)
    }

    LazyLibraryGrid(
        modifier = Modifier.fillMaxSize(),
        state = lazyGridState,
        columns = columns,
        contentPadding = contentPadding,
    ) {
        globalSearchItem(searchQuery, onGlobalSearchClicked)

        libraryItems(
            items = items,
            canDrag = canDrag,
            dragState = dragState,
            reorderableState = reorderableState,
            contentType = "library_compact_grid_item",
        ) { libraryItem, dragModifier, onItemLongClick, isDragging ->
            val manga = libraryItem.libraryManga.manga
            MangaCompactGridItem(
                dragModifier = dragModifier,
                isSelected = manga.id in selection || isDragging,
                title = manga.title.takeIf { showTitle },
                coverData = MangaCover(
                    mangaId = manga.id,
                    sourceId = manga.source,
                    isMangaFavorite = manga.favorite,
                    url = manga.thumbnailUrl,
                    lastModified = manga.coverLastModified,
                ),
                coverBadgeStart = {
                    DownloadsBadge(count = libraryItem.badges.downloadCount)
                    UnreadBadge(count = libraryItem.badges.unreadCount)
                },
                coverBadgeEnd = {
                    LanguageBadge(
                        isLocal = libraryItem.badges.isLocal,
                        sourceLanguage = libraryItem.badges.sourceLanguage,
                    )
                },
                onLongClick = onItemLongClick,
                onClick = { onClick(libraryItem.libraryManga) },
                onClickContinueReading = if (onClickContinueReading != null && libraryItem.unreadCount > 0) {
                    { onClickContinueReading(libraryItem.libraryManga) }
                } else {
                    null
                },
            )
        }
    }
}
