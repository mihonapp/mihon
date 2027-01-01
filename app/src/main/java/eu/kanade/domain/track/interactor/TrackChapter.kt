package eu.kanade.domain.track.interactor

import android.content.Context
import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.hasNewChapter
import eu.kanade.domain.track.model.hasNewVolume
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.service.DelayedTrackingUpdateWorker
import eu.kanade.domain.track.store.DelayedTrackingStore
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.ReadingProgress
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Clock
import eu.kanade.tachiyomi.data.database.models.Track as DbTrack

@Inject
class TrackChapter(
    private val getTracks: GetTracks,
    private val getManga: GetManga,
    private val sourceManager: SourceManager,
    private val trackerManager: TrackerManager,
    private val upsertTrack: UpsertTrack,
    private val delayedTrackingStore: DelayedTrackingStore,
) {

    suspend fun await(context: Context, mangaId: Long, progress: ReadingProgress, setupJobOnFailure: Boolean = true) {
        coroutineScope {
            val tracks = getTracks.await(mangaId)
            if (tracks.isEmpty()) return@coroutineScope
            val manga = getManga.await(mangaId) ?: return@coroutineScope
            val trackers = trackerManager.loggedInTrackers(sourceManager.getOrStub(manga.source), tracks)

            tracks.mapNotNull { track ->
                val service = trackers.find { it.id == track.trackerId } ?: return@mapNotNull null

                val waitingItem = delayedTrackingStore.getItems().find { it.trackId == track.id }
                val lastReadVolume = if (service.supportsVolumes) {
                    maxOf(progress.volume ?: 0.0, waitingItem?.lastVolumeRead ?: 0.0)
                } else {
                    0.0
                }
                val lastReadChapter = maxOf(progress.number ?: 0.0, waitingItem?.lastChapterRead ?: 0.0)
                val newProgress = ReadingProgress(lastReadVolume, lastReadChapter)
                if (!newProgress.hasNewVolume(track, service) && !newProgress.hasNewChapter(track, service)) {
                    return@mapNotNull null
                }

                async {
                    // A chapter that had to wait was read earlier
                    val readDate = waitingItem
                        ?.takeIf { it.lastChapterRead == lastReadChapter }
                        ?.lastReadDate
                        ?: service.toTrackDate(Clock.System.now())
                    runCatching {
                        try {
                            val refreshedTrack = service.refresh(track.toDbTrack())
                            setReadingDates(
                                track = refreshedTrack,
                                tracker = service,
                                chapterNumber = lastReadChapter,
                                startDate = waitingItem?.firstReadDate ?: readDate,
                                readDate = readDate,
                            )
                            val refreshed = refreshedTrack.toDomainTrack(idRequired = true)!!
                            val updatedTrack = refreshed
                                .copy(
                                    lastReadVolume = maxOf(refreshedTrack.last_volume_read, lastReadVolume),
                                    lastReadChapter = maxOf(refreshedTrack.last_chapter_read, lastReadChapter),
                                )
                                .toDbTrack()
                            // Trackers apply changes such as the status to this track; some return a search result
                            val _ = service.update(updatedTrack, newProgress.hasNewChapter(refreshed, service))
                            upsertTrack.await(updatedTrack.toDomainTrack(idRequired = true)!!)
                            delayedTrackingStore.remove(track.id)
                        } catch (e: Exception) {
                            delayedTrackingStore.add(track.id, lastReadVolume, lastReadChapter, readDate)
                            if (setupJobOnFailure) {
                                DelayedTrackingUpdateWorker.setupTask(context)
                            }
                            throw e
                        }
                    }
                }
            }
                .awaitAll()
                .mapNotNull { it.exceptionOrNull() }
                .forEach { logcat(LogPriority.WARN, it) }
        }
    }

    private fun setReadingDates(
        track: DbTrack,
        tracker: Tracker,
        chapterNumber: Double,
        startDate: TrackDate,
        readDate: TrackDate,
    ) {
        if (!tracker.supportsReadingDates || track.status == tracker.getCompletionStatus()) return

        val isFinishing = track.total_chapters > 0 && track.total_chapters == chapterNumber.toLong()
        // An entry that already has progress gets no start date, since it isn't known or was removed
        val hasProgress = track.last_volume_read > 0 || track.last_chapter_read > 0
        val isStarting = !hasProgress && track.status != tracker.getRereadingStatus()
        if (isStarting && track.started_reading_date == null) {
            track.started_reading_date = startDate
        }
        if (isFinishing) {
            track.finished_reading_date = readDate
        }
    }
}
