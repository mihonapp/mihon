package eu.kanade.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack

@Inject
class RefreshTracks(
    private val getTracks: GetTracks,
    private val getManga: GetManga,
    private val sourceManager: SourceManager,
    private val trackerManager: TrackerManager,
    private val upsertTrack: UpsertTrack,
    private val syncChapterProgressWithTrack: SyncChapterProgressWithTrack,
) {

    /**
     * Fetches updated tracking data from all logged in trackers.
     *
     * @return Failed updates.
     */
    suspend fun await(mangaId: Long): List<Pair<Tracker?, Throwable>> {
        return supervisorScope {
            val manga = getManga.await(mangaId) ?: return@supervisorScope emptyList()
            val tracks = getTracks.await(mangaId)
            return@supervisorScope trackerManager.loggedInTrackers(sourceManager.getOrStub(manga.source), tracks)
                .mapNotNull { service -> tracks.find { it.trackerId == service.id }?.let { it to service } }
                .map { (track, service) ->
                    async(Dispatchers.IO) {
                        return@async try {
                            val updatedTrack = service.refresh(track.toDbTrack()).toDomainTrack()!!
                            upsertTrack.await(updatedTrack)
                            syncChapterProgressWithTrack.await(mangaId, updatedTrack, service)
                            null
                        } catch (e: Throwable) {
                            service to e
                        }
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
    }
}
