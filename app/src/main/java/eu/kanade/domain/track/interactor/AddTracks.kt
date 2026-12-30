package eu.kanade.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack

@Inject
class AddTracks(
    private val upsertTrack: UpsertTrack,
    private val syncChapterProgressWithTrack: SyncChapterProgressWithTrack,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val trackerManager: TrackerManager,
    private val getHistory: GetHistory,
    private val getTracks: GetTracks,
) {

    // TODO: update all trackers based on common data
    suspend fun bind(tracker: Tracker, item: Track, mangaId: Long) = withContext(Dispatchers.IO) {
        val allChapters = getChaptersByMangaId.await(mangaId)
        val hasReadChapters = allChapters.any { it.read }
        val _ = tracker.bind(item, hasReadChapters)

        var track = item.toDomainTrack(idRequired = false) ?: return@withContext

        upsertTrack.await(track)

        // TODO: merge into [SyncChapterProgressWithTrack]?
        // Update chapter progress if newer chapters marked read locally
        if (hasReadChapters) {
            val latestLocalReadChapterNumber = allChapters
                .sortedBy { it.chapterNumber }
                .takeWhile { it.read }
                .lastOrNull()
                ?.chapterNumber ?: -1.0

            val readDates = getHistory.await(mangaId).mapNotNull { it.readAt }
            val startDate = track.startDate ?: readDates.minOrNull()?.let(tracker::toTrackDate)
            var finishDate = track.finishDate

            if (latestLocalReadChapterNumber > track.lastChapterRead) {
                val updatedTrack = track.copy(lastChapterRead = latestLocalReadChapterNumber).toDbTrack()
                // Completes the track with today as its finish date when this was the last chapter
                tracker.setRemoteLastChapterRead(updatedTrack, latestLocalReadChapterNumber.toInt())
                // The call above only takes whole chapters
                track = updatedTrack
                    .toDomainTrack(idRequired = false)!!
                    .copy(lastChapterRead = latestLocalReadChapterNumber)
                if (track.finishDate != finishDate) {
                    finishDate = finishDate ?: readDates.maxOrNull()?.let(tracker::toTrackDate) ?: track.finishDate
                }
            }

            if (startDate != track.startDate || finishDate != track.finishDate) {
                track = track.copy(startDate = startDate, finishDate = finishDate)
                // Sends the finish date too
                tracker.setRemoteStartDate(track.toDbTrack(), startDate)
            }
        }

        syncChapterProgressWithTrack.await(mangaId, track, tracker)
    }

    suspend fun bindEnhancedTrackers(manga: Manga, source: Source) = withContext(Dispatchers.IO) {
        trackerManager.loggedInTrackers(source, getTracks.await(manga.id))
            .filterIsInstance<EnhancedTracker>()
            .forEach { service ->
                try {
                    service.match(manga)?.let { track ->
                        track.manga_id = manga.id
                        val _ = (service as Tracker).bind(track)
                        upsertTrack.await(track.toDomainTrack(idRequired = false)!!)

                        syncChapterProgressWithTrack.await(
                            manga.id,
                            track.toDomainTrack(idRequired = false)!!,
                            service,
                        )
                    }
                } catch (e: Exception) {
                    logcat(
                        LogPriority.WARN,
                        e,
                    ) { "Could not match manga: ${manga.title} with service $service" }
                }
            }
    }
}
