package tachiyomi.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.chapter.model.ChapterSummary
import tachiyomi.domain.chapter.repository.ChapterRepository

@Inject
class GetChapterSummaryByMangaId(
    private val chapterRepository: ChapterRepository,
) {

    suspend fun await(mangaId: Long): ChapterSummary {
        val chapters = chapterRepository.getChapterByMangaId(mangaId)
            .filterNot { it.removed }
        val latestChapter = chapters
            .filter { it.number != null }
            .maxByOrNull { it.number!! }
            ?: chapters
                .filter { it.volume != null }
                .maxByOrNull { it.volume!! }
        return ChapterSummary(
            chapterCount = chapters.size.toLong(),
            latestChapter = latestChapter,
        )
    }
}
