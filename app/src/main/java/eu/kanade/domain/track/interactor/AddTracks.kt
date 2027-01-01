package eu.kanade.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.hasNewChapter
import eu.kanade.domain.track.model.hasNewVolume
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
import tachiyomi.domain.chapter.model.toReadingProgress
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack
import kotlin.time.Clock

@Inject
class AddTracks(
    private val upsertTrack: UpsertTrack,
    private val syncChapterProgressWithTrack: SyncChapterProgressWithTrack,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val trackerManager: TrackerManager,
    private val getHistory: GetHistory,
    private val getTracks: GetTracks,
) {

    suspend fun bind(tracker: Tracker, item: Track, mangaId: Long) = withContext(Dispatchers.IO) {
        val allChapters = getChaptersByMangaId.await(mangaId)
        val hasReadChapters = allChapters.any { it.read }
        val _ = tracker.bind(item, hasReadChapters)

        val track = item.toDomainTrack(idRequired = false) ?: return@withContext
        upsertTrack.await(track)

        if (tracker is EnhancedTracker) {
            syncChapterProgressWithTrack.await(mangaId, track, tracker)
            return@withContext
        }

        if (!hasReadChapters) return@withContext

        val progress = allChapters.toReadingProgress()
        val hasNewVolume = progress.hasNewVolume(track, tracker)
        val hasNewChapter = progress.hasNewChapter(track, tracker)
        val lastReadChapter = progress.number ?: 0.0
        val readDates = if (tracker.supportsReadingDates) {
            getHistory.await(mangaId).mapNotNull { it.readAt }
        } else {
            emptyList()
        }
        val startDate = if (tracker.supportsReadingDates) {
            track.startDate ?: readDates.minOrNull()?.let(tracker::toTrackDate)
        } else {
            track.startDate
        }
        val isCompleting = hasNewChapter &&
            track.totalChapters > 0 &&
            lastReadChapter.toLong() == track.totalChapters
        val finishDate = if (isCompleting && tracker.supportsReadingDates) {
            track.finishDate
                ?: readDates.maxOrNull()?.let(tracker::toTrackDate)
                ?: tracker.toTrackDate(Clock.System.now())
        } else {
            track.finishDate
        }

        if (!hasNewVolume && !hasNewChapter && startDate == track.startDate && finishDate == track.finishDate) {
            return@withContext
        }

        val progressVolume = progress.volume?.takeIf { tracker.supportsVolumes } ?: 0.0
        val completedVolume = if (isCompleting && tracker.supportsVolumes && track.totalVolumes > 0) {
            track.totalVolumes.toDouble()
        } else {
            0.0
        }
        val updatedTrack = track
            .copy(
                lastReadVolume = maxOf(track.lastReadVolume, progressVolume, completedVolume),
                lastReadChapter = if (hasNewChapter) {
                    maxOf(track.lastReadChapter, lastReadChapter)
                } else {
                    track.lastReadChapter
                },
                status = if (isCompleting) tracker.getCompletionStatus() else track.status,
                startDate = startDate,
                finishDate = finishDate,
            )
            .toDbTrack()
        val _ = tracker.update(updatedTrack, hasNewChapter)
        updatedTrack.toDomainTrack(idRequired = false)?.let { upsertTrack.await(it) }
    }

    suspend fun bindEnhancedTrackers(manga: Manga, source: Source) = withContext(Dispatchers.IO) {
        trackerManager.loggedInTrackers(source, getTracks.await(manga.id))
            .filterIsInstance<EnhancedTracker>()
            .forEach { service ->
                try {
                    service.match(manga)?.let { track ->
                        track.manga_id = manga.id
                        bind(service as Tracker, track, manga.id)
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
