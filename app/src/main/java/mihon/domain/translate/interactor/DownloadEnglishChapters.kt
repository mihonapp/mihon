package mihon.domain.translate.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.download.DownloadManager
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.model.Manga

/** Downloads the English version of the chapters of an entry that are downloaded. */
@Inject
class DownloadEnglishChapters(
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val findEnglishChapters: FindEnglishChapters,
    private val downloadManager: DownloadManager,
) {

    suspend fun await(manga: Manga) {
        val chapters = getChaptersByMangaId.await(manga.id)
        val downloadedIds = downloadManager.getDownloadedChapterIds(chapters, manga)
        val downloadedChapters = chapters.filter { it.id in downloadedIds }
        if (downloadedChapters.isEmpty()) return
        val english = findEnglishChapters.await(manga, downloadedChapters) ?: return
        downloadManager.downloadChapters(english.manga, english.chapters)
    }
}
