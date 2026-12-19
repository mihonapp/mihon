package eu.kanade.tachiyomi.util.chapter

import eu.kanade.domain.chapter.model.applyFilters
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.manga.ChapterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Clock

/**
 * Gets the next unread chapter that can be read now, with filters and sorting applied
 */
fun List<Chapter>.getNextUnread(
    manga: Manga,
    downloadedOnly: Boolean,
    downloadManager: DownloadManager,
): Chapter? {
    val now = Clock.System.now()
    val isNext = { chapter: Chapter -> !chapter.read && downloadManager.isChapterReadable(chapter, manga, now) }
    return applyFilters(manga, downloadedOnly, downloadManager).let { chapters ->
        if (manga.sortDescending()) {
            chapters.findLast(isNext)
        } else {
            chapters.find(isNext)
        }
    }
}

/**
 * Gets the next unread chapter that can be read now, with filters and sorting applied
 */
fun List<ChapterList.Item>.getNextUnread(manga: Manga, downloadedOnly: Boolean): Chapter? {
    val now = Clock.System.now()
    val isNext = { item: ChapterList.Item -> !item.chapter.read && item.isReadableAt(now) }
    return applyFilters(manga, downloadedOnly).let { chapters ->
        if (manga.sortDescending()) {
            chapters.findLast(isNext)
        } else {
            chapters.find(isNext)
        }
    }?.chapter
}
