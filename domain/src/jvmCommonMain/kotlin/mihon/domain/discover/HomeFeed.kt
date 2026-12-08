package mihon.domain.discover

import tachiyomi.domain.chapter.model.Chapter

data class HomeItem(val mangaId: Long, val title: String, val coverUrl: String?)

fun mergeHomeItems(recentlyRead: List<HomeItem>, library: List<HomeItem>, limit: Int): List<HomeItem> {
    return (recentlyRead + library)
        .distinctBy { it.mangaId }
        .take(limit)
}

/** The chapter "continue reading" should open: the last opened one, or what follows it once finished. */
fun resolveResumeChapter(chapters: List<Chapter>, lastOpenedId: Long?): Chapter? {
    // Sources list the newest chapter first, so reading order is descending source order.
    val readingOrder = chapters.sortedByDescending { it.sourceOrder }
    val lastOpenedIndex = readingOrder.indexOfFirst { it.id == lastOpenedId }
    if (lastOpenedIndex < 0) {
        return readingOrder.firstOrNull { !it.read } ?: readingOrder.firstOrNull()
    }

    return readingOrder.drop(lastOpenedIndex).firstOrNull { !it.read }
        ?: readingOrder[lastOpenedIndex]
}
