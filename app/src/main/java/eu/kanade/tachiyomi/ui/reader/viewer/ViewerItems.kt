package eu.kanade.tachiyomi.ui.reader.viewer

import eu.kanade.tachiyomi.ui.reader.model.ChapterJoinGap
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences

data class ViewerChapterJoin(
    val mode: ReaderPreferences.ChapterJoinMode,
    val gapPx: Int,
    val insertGapItems: Boolean,
    val loadingEarlierChapter: ReaderChapter? = null,
    val loadingLaterChapter: ReaderChapter? = null,
)

/**
 * The items of a viewer for [chapters], top to bottom: the previous chapter's pages, its transition, [currentPages],
 * then the next transition and chapter's pages, so moving between chapters is seamless. A transition is left out
 * when its chapter is loaded and adjacent, unless [forceTransition].
 */
fun viewerItems(
    chapters: ViewerChapters,
    forceTransition: Boolean,
    join: ViewerChapterJoin,
    currentPages: List<ReaderPage>? = chapters.currChapter.pages,
): MutableList<Any> {
    if (join.mode == ReaderPreferences.ChapterJoinMode.CONTINUOUS && chapters.joinedChapters.size > 1) {
        return viewerJoinedItems(chapters.joinedChapters, forceTransition, join)
    }
    val items = mutableListOf<Any>()

    val prevHasMissingChapters = calculateChapterGap(chapters.currChapter, chapters.prevChapter) > 0
    val nextHasMissingChapters = calculateChapterGap(chapters.nextChapter, chapters.currChapter) > 0

    val showPrevTransition = prevHasMissingChapters ||
        chapters.prevChapter?.state !is ReaderChapter.State.Loaded ||
        (join.mode == ReaderPreferences.ChapterJoinMode.DEFAULT && forceTransition)
    val showNextTransition = nextHasMissingChapters ||
        chapters.nextChapter?.state !is ReaderChapter.State.Loaded ||
        (join.mode == ReaderPreferences.ChapterJoinMode.DEFAULT && forceTransition)

    chapters.prevChapter?.pages?.let(items::addAll)

    when {
        showPrevTransition -> items.add(ChapterTransition.Prev(chapters.currChapter, chapters.prevChapter))
        join.insertGapItems &&
            join.mode == ReaderPreferences.ChapterJoinMode.CONTINUOUS &&
            join.gapPx > 0 &&
            chapters.prevChapter != null ->
                items.add(ChapterJoinGap(join.gapPx, chapters.prevChapter.chapter.id))
    }

    currentPages?.let(items::addAll)

    when {
        showNextTransition -> items.add(ChapterTransition.Next(chapters.currChapter, chapters.nextChapter))
        join.insertGapItems &&
            join.mode == ReaderPreferences.ChapterJoinMode.CONTINUOUS &&
            join.gapPx > 0 &&
            chapters.nextChapter != null ->
                items.add(ChapterJoinGap(join.gapPx, chapters.currChapter.chapter.id))
    }

    chapters.nextChapter?.pages?.let(items::addAll)

    return items
}

private fun viewerJoinedItems(
    joined: List<ReaderChapter>,
    forceTransition: Boolean,
    join: ViewerChapterJoin,
): MutableList<Any> {
    val items = mutableListOf<Any>()
    val firstJoined = joined.firstOrNull()
    val lastJoined = joined.lastOrNull()
    if (join.loadingEarlierChapter != null && firstJoined != null) {
        items.add(ChapterTransition.Prev(firstJoined, join.loadingEarlierChapter))
    }
    for (index in joined.indices) {
        joined[index].pages?.let(items::addAll)
        if (index == joined.lastIndex) continue

        val before = joined[index]
        val after = joined[index + 1]
        val missingChapters = calculateChapterGap(after, before) > 0
        val showTransition = when (join.mode) {
            ReaderPreferences.ChapterJoinMode.CONTINUOUS -> missingChapters
            else ->
                missingChapters ||
                    after.state !is ReaderChapter.State.Loaded ||
                    before.state !is ReaderChapter.State.Loaded ||
                    (join.mode == ReaderPreferences.ChapterJoinMode.DEFAULT && forceTransition)
        }
        when {
            showTransition -> items.add(ChapterTransition.Next(before, after))
            join.insertGapItems &&
                join.mode == ReaderPreferences.ChapterJoinMode.CONTINUOUS &&
                join.gapPx > 0 -> items.add(ChapterJoinGap(join.gapPx, before.chapter.id))
        }
    }
    if (join.loadingLaterChapter != null && lastJoined != null) {
        items.add(ChapterTransition.Next(lastJoined, join.loadingLaterChapter))
    }
    return items
}
