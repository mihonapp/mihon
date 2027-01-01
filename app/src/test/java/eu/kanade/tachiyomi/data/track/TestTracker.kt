package eu.kanade.tachiyomi.data.track

import dev.icerock.moko.resources.StringResource
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import io.mockk.mockk
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import java.io.IOException
import tachiyomi.domain.track.model.Track as DomainTrack

/** Remembers what it's sent, since it has no server. */
class TestTracker : BaseTracker(
    id = 1,
    name = "Test",
    dependencies = TrackerDependencies(
        context = mockk(),
        trackPreferences = TrackPreferences(InMemoryPreferenceStore()),
        networkHelper = lazyOf(mockk()),
        addTracks = lazyOf(mockk()),
        upsertTrack = lazyOf(mockk(relaxed = true)),
    ),
) {

    val sentTracks = mutableListOf<DomainTrack>()
    val sentDidReadChapter = mutableListOf<Boolean>()

    var isOffline = false

    override val supportsReadingDates = true

    override var supportsVolumes = false

    override val supportsFractionalChapters = true

    override val isLoggedIn = true

    override fun getStatusList() = listOf(READING, COMPLETED, PLAN_TO_READ, REREADING)

    override fun getReadingStatus() = READING

    override fun getCompletionStatus() = COMPLETED

    override fun getRereadingStatus() = REREADING

    override suspend fun update(track: Track, didReadChapter: Boolean): Track {
        if (isOffline) throw IOException()
        sentTracks += track.toDomainTrack(idRequired = false)!!
        sentDidReadChapter += didReadChapter
        return track
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track {
        return track.apply { if (hasReadChapters) status = READING }
    }

    override suspend fun refresh(track: Track) = track

    override fun getLogo() = throw UnsupportedOperationException()

    override fun getStatus(status: Long): StringResource = throw UnsupportedOperationException()

    override fun getScoreList() = throw UnsupportedOperationException()

    override fun displayScore(track: DomainTrack) = throw UnsupportedOperationException()

    override suspend fun search(query: String): List<TrackSearch> = throw UnsupportedOperationException()

    override suspend fun login(username: String, password: String) = throw UnsupportedOperationException()

    override suspend fun updateUserConfig() = throw UnsupportedOperationException()

    companion object {
        const val READING = 1L
        const val COMPLETED = 2L
        const val PLAN_TO_READ = 3L
        const val REREADING = 4L
    }
}
