package eu.kanade.tachiyomi.util.chapter

import eu.kanade.domain.chapter.model.applyFilters
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.manga.ChapterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

/**
 * Gets next unread chapter that can be read, with filters and sorting applied
 */
fun List<Chapter>.getNextUnread(
    manga: Manga,
    downloadedOnly: Boolean,
    downloadManager: DownloadManager,
): Chapter? {
    val isNext = { chapter: Chapter ->
        !chapter.read &&
            chapter.isAvailable(manga, downloadManager) &&
            downloadManager.isChapterReadable(chapter, manga)
    }
    return applyFilters(manga, downloadedOnly, downloadManager).let { chapters ->
        if (manga.sortDescending()) {
            chapters.findLast(isNext)
        } else {
            chapters.find(isNext)
        }
    }
}

/**
 * Gets next unread chapter that can be read, with filters and sorting applied
 */
fun List<ChapterList.Item>.getNextUnread(manga: Manga, downloadedOnly: Boolean): Chapter? {
    val isNext = { item: ChapterList.Item ->
        !item.chapter.read && item.isAvailable && item.isReadableAt()
    }
    return applyFilters(manga, downloadedOnly).let { chapters ->
        if (manga.sortDescending()) {
            chapters.findLast(isNext)
        } else {
            chapters.find(isNext)
        }
    }?.chapter
}
