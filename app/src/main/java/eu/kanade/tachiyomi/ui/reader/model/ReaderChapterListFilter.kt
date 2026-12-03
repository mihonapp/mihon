package eu.kanade.tachiyomi.ui.reader.model

import tachiyomi.domain.chapter.model.Chapter

data class ReaderChapterListFilter(
    val unreadOnly: Boolean = false,
    val bookmarkedOnly: Boolean = false,
    val downloadedOnly: Boolean = false,
) {
    val isActive: Boolean
        get() = unreadOnly || bookmarkedOnly || downloadedOnly
}

fun List<Chapter>.applyChapterListFilter(
    listFilter: ReaderChapterListFilter,
    isDownloaded: (Chapter) -> Boolean,
): List<Chapter> {
    if (!listFilter.isActive) return this
    return filter { chapter ->
        (!listFilter.unreadOnly || !chapter.read) &&
            (!listFilter.bookmarkedOnly || chapter.bookmark) &&
            (!listFilter.downloadedOnly || isDownloaded(chapter))
    }
}
