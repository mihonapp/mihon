package tachiyomi.domain.history.model

enum class HistorySort {
    LastRead,
    Title,
    ChapterNumber,
    ReadDuration,
}

fun List<HistoryWithRelations>.sortedBy(sort: HistorySort, isDescending: Boolean): List<HistoryWithRelations> {
    val comparator: Comparator<HistoryWithRelations> = when (sort) {
        HistorySort.LastRead -> compareBy { it.readAt }
        HistorySort.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        HistorySort.ChapterNumber -> compareBy { it.chapterNumber }
        HistorySort.ReadDuration -> compareBy { it.totalReadDuration }
    }
    return sortedWith(if (isDescending) comparator.reversed() else comparator)
}
