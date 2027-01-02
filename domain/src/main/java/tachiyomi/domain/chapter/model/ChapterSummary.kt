package tachiyomi.domain.chapter.model

data class ChapterSummary(
    val chapterCount: Long,
    val latestChapter: Chapter?,
)
