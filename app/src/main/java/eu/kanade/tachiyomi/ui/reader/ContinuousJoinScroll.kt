package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage

/** Render buffer and viewport helpers for continuous chapter join (webtoon). */
internal object ContinuousJoinScroll {

    enum class ExpandDirection {
        EARLIER,
        LATER,
    }

    data class ExpandStep(
        val direction: ExpandDirection,
        val chapters: List<ReaderChapter>,
        val joined: List<ReaderChapter>,
    )

    fun renderBuffer(
        chapterList: List<ReaderChapter>,
        topChapter: ReaderChapter,
        bottomChapter: ReaderChapter,
        bufferBack: Int,
        bufferForward: Int,
    ): List<ReaderChapter> {
        val topPos = chapterList.indexOf(topChapter)
        val bottomPos = chapterList.indexOf(bottomChapter)
        if (topPos == -1 || bottomPos == -1) return emptyList()
        val start = maxOf(0, topPos - bufferBack)
        val end = minOf(chapterList.lastIndex, bottomPos + bufferForward)
        return chapterList.subList(start, end + 1)
    }

    fun bufferCovers(
        chapterList: List<ReaderChapter>,
        joined: List<ReaderChapter>,
        desired: List<ReaderChapter>,
    ): Boolean {
        if (joined.isEmpty() || desired.isEmpty()) return false
        val joinedStart = chapterList.indexOf(joined.first())
        val joinedEnd = chapterList.indexOf(joined.last())
        val desiredStart = chapterList.indexOf(desired.first())
        val desiredEnd = chapterList.indexOf(desired.last())
        if (joinedStart == -1 || joinedEnd == -1 || desiredStart == -1 || desiredEnd == -1) {
            return false
        }
        return joinedStart <= desiredStart && joinedEnd >= desiredEnd
    }

    fun sameChapterSpan(a: List<ReaderChapter>, b: List<ReaderChapter>): Boolean {
        if (a.size != b.size) return false
        return a.zip(b).all { (left, right) -> left.chapter.id == right.chapter.id }
    }

    fun readerPageAtOrAfter(items: List<Any>, fromPosition: Int): ReaderPage? {
        if (fromPosition < 0) return null
        val end = items.lastIndex
        for (position in fromPosition..end) {
            (items.getOrNull(position) as? ReaderPage)?.let { return it }
        }
        return null
    }

    fun readerPageAtOrBefore(items: List<Any>, toPosition: Int): ReaderPage? {
        if (toPosition < 0) return null
        for (position in toPosition downTo 0) {
            (items.getOrNull(position) as? ReaderPage)?.let { return it }
        }
        return null
    }

    fun firstReaderPagePosition(fromPosition: Int, items: List<Any>): Int {
        if (fromPosition < 0) return fromPosition
        for (position in fromPosition until items.size) {
            if (items.getOrNull(position) is ReaderPage) {
                return position
            }
        }
        return fromPosition
    }

    fun edgePagePosition(chapter: ReaderChapter, firstPage: Boolean, items: List<Any>): Int {
        val page = if (firstPage) chapter.pages?.firstOrNull() else chapter.pages?.lastOrNull()
        if (page == null) return -1
        return items.indexOf(page)
    }

    /**
     * When the reader reaches a strip edge, inserts every chapter the margin is still missing.
     * One chapter per gesture leaves the edge on screen, so the next gesture immediately asks
     * for another rebuild. The join buffer never shrinks here.
     */
    fun nextExpandStep(
        chapterList: List<ReaderChapter>,
        currentJoined: List<ReaderChapter>,
        desiredJoined: List<ReaderChapter>,
        atStripStart: Boolean,
        atStripEnd: Boolean,
    ): ExpandStep? {
        if (currentJoined.isEmpty() || desiredJoined.isEmpty()) return null
        if (bufferCovers(chapterList, currentJoined, desiredJoined)) return null

        val currentStart = chapterList.indexOf(currentJoined.first())
        val currentEnd = chapterList.indexOf(currentJoined.last())
        val desiredStart = chapterList.indexOf(desiredJoined.first())
        val desiredEnd = chapterList.indexOf(desiredJoined.last())
        if (currentStart == -1 || currentEnd == -1 || desiredStart == -1 || desiredEnd == -1) {
            return null
        }

        val earlier = atStripStart && desiredStart < currentStart
        val later = atStripEnd && desiredEnd > currentEnd
        if (!earlier && !later) return null

        val start = if (earlier) desiredStart else currentStart
        val end = if (later) desiredEnd else currentEnd
        val direction = when {
            earlier && !later -> ExpandDirection.EARLIER
            later && !earlier -> ExpandDirection.LATER
            currentStart - desiredStart >= desiredEnd - currentEnd -> ExpandDirection.EARLIER
            else -> ExpandDirection.LATER
        }
        return ExpandStep(
            direction = direction,
            chapters = chapterList.subList(start, currentStart) + chapterList.subList(currentEnd + 1, end + 1),
            joined = chapterList.subList(start, end + 1),
        )
    }
}
