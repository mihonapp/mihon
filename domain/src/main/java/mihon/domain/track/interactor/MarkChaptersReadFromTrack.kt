package mihon.domain.track.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.track.model.Track

/**
 * Marks the manga's unread chapters up to the track's last read chapter as read.
 *
 * Writes go straight to the chapter table rather than through the reader's mark-as-read flow, so they don't push
 * progress back to the trackers.
 */
@Inject
class MarkChaptersReadFromTrack(
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val updateChapter: UpdateChapter,
) {

    suspend fun await(track: Track) {
        val lastChapterRead = track.lastChapterRead
        if (lastChapterRead <= 0.0) return

        val chapterUpdates = getChaptersByMangaId.await(track.mangaId)
            .filter { chapter ->
                // Unnumbered chapters such as extras can't be matched to the tracker's progress
                val isNumbered = chapter.chapterNumber > 0.0
                !chapter.read && isNumbered && chapter.chapterNumber <= lastChapterRead
            }
            .map { chapter -> ChapterUpdate(chapter.id) { read = true } }
        if (chapterUpdates.isEmpty()) return

        updateChapter.awaitAll(chapterUpdates)
    }
}
