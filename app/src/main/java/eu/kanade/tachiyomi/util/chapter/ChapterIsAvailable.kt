package eu.kanade.tachiyomi.util.chapter

import eu.kanade.tachiyomi.data.download.DownloadManager
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

/**
 * Returns whether the chapter can still be read, either from the source or from a local download.
 */
fun Chapter.isAvailable(manga: Manga, downloadManager: DownloadManager): Boolean {
    return !removed || downloadManager.isChapterDownloaded(name, scanlator, url, manga.title, manga.source)
}
