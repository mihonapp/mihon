package eu.kanade.domain.chapter.model

import eu.kanade.domain.manga.model.downloadedFilter
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.manga.ChapterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.applyFilter
import tachiyomi.source.local.isLocal
import kotlin.time.Clock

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
    val lockedFilter = manga.lockedFilter
    val now = Clock.System.now()

    fun Chapter.isDownloaded(): Boolean {
        return isLocalManga || downloadManager.isChapterDownloaded(name, scanlator, url, manga.title, manga.source)
    }

    return filter { chapter -> applyFilter(unreadFilter) { !chapter.read } }
        .filter { chapter -> applyFilter(bookmarkedFilter) { chapter.bookmark } }
        .filter { chapter -> applyFilter(downloadedFilter) { chapter.isDownloaded() } }
        .filter { chapter ->
            applyFilter(lockedFilter) { chapter.contentAccess.isLockedAt(now) && !chapter.isDownloaded() }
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
    val lockedFilter = manga.lockedFilter
    val now = Clock.System.now()
    return asSequence()
        .filter { (chapter) -> applyFilter(unreadFilter) { !chapter.read } }
        .filter { (chapter) -> applyFilter(bookmarkedFilter) { chapter.bookmark } }
        .filter { applyFilter(downloadedFilter) { it.isDownloaded || isLocalManga } }
        .filter { applyFilter(lockedFilter) { !it.isReadableAt(now) } }
        .sortedWith { (chapter1), (chapter2) -> getChapterSort(manga).invoke(chapter1, chapter2) }
}
