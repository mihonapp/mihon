package eu.kanade.domain.chapter.model

import eu.kanade.domain.manga.model.downloadedFilter
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.manga.ChapterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.applyFilter
import tachiyomi.source.local.isLocal

/**
 * Applies the view filters to the list of chapters obtained from the database.
 * @return an observable of the list of chapters filtered and sorted.
 */
fun List<Chapter>.applyFilters(
    manga: Manga,
    downloadedOnly: Boolean,
    downloadManager: DownloadManager,
): List<Chapter> {
    val isLocalManga = manga.isLocal()
    val unreadFilter = manga.unreadFilter
    val downloadedFilter = manga.downloadedFilter(downloadedOnly)
    val bookmarkedFilter = manga.bookmarkedFilter
    val removedFilter = manga.removedFilter
    val lockedFilter = manga.lockedFilter

    return filter { chapter -> applyFilter(unreadFilter) { !chapter.read } }
        .filter { chapter -> applyFilter(bookmarkedFilter) { chapter.bookmark } }
        .filter { chapter -> applyFilter(removedFilter) { chapter.removed } }
        .filter { chapter ->
            applyFilter(downloadedFilter) {
                val downloaded = downloadManager.isChapterDownloaded(
                    chapter.name,
                    chapter.scanlator,
                    chapter.url,
                    manga.title,
                    manga.source,
                )
                downloaded || (isLocalManga && !chapter.removed)
            }
        }
        .filter { chapter ->
            applyFilter(lockedFilter) { !downloadManager.isChapterReadable(chapter, manga) }
        }
        .sortedWith(getChapterSort(manga))
}

/**
 * Applies the view filters to the list of chapters obtained from the database.
 * @return an observable of the list of chapters filtered and sorted.
 */
fun List<ChapterList.Item>.applyFilters(manga: Manga, downloadedOnly: Boolean): Sequence<ChapterList.Item> {
    val isLocalManga = manga.isLocal()
    val unreadFilter = manga.unreadFilter
    val downloadedFilter = manga.downloadedFilter(downloadedOnly)
    val bookmarkedFilter = manga.bookmarkedFilter
    val removedFilter = manga.removedFilter
    val lockedFilter = manga.lockedFilter
    val chapterSort = getChapterSort(manga)
    return asSequence()
        .filter { (chapter) -> applyFilter(unreadFilter) { !chapter.read } }
        .filter { (chapter) -> applyFilter(bookmarkedFilter) { chapter.bookmark } }
        .filter { (chapter) -> applyFilter(removedFilter) { chapter.removed } }
        .filter { applyFilter(downloadedFilter) { it.isDownloaded || (isLocalManga && !it.chapter.removed) } }
        .filter { applyFilter(lockedFilter) { !it.isReadableAt() } }
        .sortedWith { (chapter1), (chapter2) -> chapterSort(chapter1, chapter2) }
}
