package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga

@Inject
class ClearRemovedChapters(
    private val chapterRepository: ChapterRepository,
    private val downloadProvider: DownloadProvider,
) {
    suspend fun await(manga: Manga, source: Source, chapters: List<Chapter>) {
        if (chapters.isEmpty()) return

        val downloadedChapterIds = downloadProvider.findDownloadedChapterIds(chapters, manga, source)
        val clearableIds = chapters
            .filter { it.removed && !it.bookmark && it.id !in downloadedChapterIds }
            .map { it.id }
        if (clearableIds.isNotEmpty()) {
            chapterRepository.clearRemoved(manga.id, clearableIds)
        }
    }
}
