package eu.kanade.domain.track.interactor

import android.content.Context
import dev.zacsweers.metro.Inject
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

    suspend fun await(context: Context, mangaId: Long, chapterNumber: Double, setupJobOnFailure: Boolean = true) {
        coroutineScope {
            val tracks = getTracks.await(mangaId)
            if (tracks.isEmpty()) return@coroutineScope
            val manga = getManga.await(mangaId) ?: return@coroutineScope
            val trackers = trackerManager.loggedInTrackers(sourceManager.getOrStub(manga.source), tracks)

            tracks.mapNotNull { track ->
                val service = trackers.find { it.id == track.trackerId }
                if (service == null || chapterNumber <= track.lastChapterRead) {
                    return@mapNotNull null
                }

                async {
                    val waitingItem = delayedTrackingStore
                        .getItems()
                        .find { it.trackId == track.id }
                    // A chapter that had to wait was read earlier
                    val readDate = waitingItem
                        ?.takeIf { it.lastChapterRead == chapterNumber.toFloat() }
                        ?.lastReadDate
                        ?: service.toTrackDate(Clock.System.now())
                    runCatching {
                        try {
                            val refreshedTrack = service.refresh(track.toDbTrack())
                            setReadingDates(
                                track = refreshedTrack,
                                tracker = service,
                                chapterNumber = chapterNumber,
                                startDate = waitingItem?.firstReadDate ?: readDate,
                                readDate = readDate,
                            )
                            val updatedTrack = refreshedTrack
                                .toDomainTrack(idRequired = true)!!
                                .copy(lastChapterRead = chapterNumber)
                                .toDbTrack()
                            // Trackers apply changes such as the status to this track; some return a search result
                            val _ = service.update(updatedTrack, true)
                            upsertTrack.await(updatedTrack.toDomainTrack(idRequired = true)!!)
                            delayedTrackingStore.remove(track.id)
                        } catch (e: Exception) {
                            delayedTrackingStore.add(track.id, chapterNumber, readDate)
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
        val isStarting = track.last_chapter_read == 0.0 && track.status != tracker.getRereadingStatus()
        if (isStarting && track.started_reading_date == null) {
            track.started_reading_date = startDate
        }
        if (isFinishing) {
            track.finished_reading_date = readDate
        }
    }
}
