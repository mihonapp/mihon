package eu.kanade.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.applyProgress
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.model.toReadingProgress
import tachiyomi.domain.track.interactor.UpsertTrack
import tachiyomi.domain.track.model.Track

@Inject
class SyncChapterProgressWithTrack(
    private val updateChapter: UpdateChapter,
    private val upsertTrack: UpsertTrack,
    private val getChaptersByMangaId: GetChaptersByMangaId,
) {

    suspend fun await(
        mangaId: Long,
        remoteTrack: Track,
        tracker: Tracker,
    ) {
        if (tracker !is EnhancedTracker) {
            return
        }

        val sortedChapters = getChaptersByMangaId.await(mangaId)
            .filter { it.number != null }
            .sortedBy { it.number }

        val chapterUpdates = sortedChapters
            .filter { chapter ->
                val number = chapter.number?.value
                number != null && number <= remoteTrack.lastReadChapter && !chapter.read
            }
            .map { ChapterUpdate(it.id) { read = true } }

        // only take into account continuous reading
        val progress = sortedChapters.takeWhile { it.read }.toReadingProgress()
        val updatedTrack = remoteTrack.applyProgress(progress, tracker).track.toDbTrack()

        try {
            val _ = tracker.update(updatedTrack)
            updateChapter.awaitAll(chapterUpdates)
            upsertTrack.await(updatedTrack.toDomainTrack(idRequired = false)!!)
        } catch (e: Throwable) {
            logcat(LogPriority.WARN, e)
        }
    }
}
