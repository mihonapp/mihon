package eu.kanade.tachiyomi.data.track.komga

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.serialization.json.Json
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.domain.track.model.Track as DomainTrack

@Inject
@SingleIn(AppScope::class)
class Komga(
    dependencies: TrackerDependencies,
    private val json: Json,
    private val getManga: Lazy<GetManga>,
    private val sourceManager: Lazy<SourceManager>,
) : BaseTracker(6L, "Komga", dependencies),
    EnhancedTracker {

    companion object {
        const val UNREAD = 1L
        const val READING = 2L
        const val COMPLETED = 3L
    }

    val api by lazy { KomgaApi(id, json) }

    override val supportsFractionalChapters: Boolean = true

    override fun getLogo() = R.drawable.brand_komga

    override fun getStatusList(): List<Long> = listOf(UNREAD, READING, COMPLETED)

    override fun getStatus(status: Long): StringResource? = when (status) {
        UNREAD -> MR.strings.unread
        READING -> MR.strings.reading
        COMPLETED -> MR.strings.completed
        else -> null
    }

    override fun getReadingStatus(): Long = READING

    override fun getRereadingStatus(): Long = -1

    override fun getCompletionStatus(): Long = COMPLETED

    override fun getScoreList(): List<String> = listOf()

    override fun displayScore(track: DomainTrack): String = ""

    override suspend fun update(track: Track, didReadChapter: Boolean): Track {
        if (track.status != COMPLETED) {
            if (didReadChapter) {
                if (track.last_chapter_read.toLong() == track.total_chapters && track.total_chapters > 0) {
                    track.status = COMPLETED
                } else {
                    track.status = READING
                }
            }
        }

        return api.updateProgress(getSource(track), track)
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track {
        return track
    }

    override suspend fun search(query: String): List<TrackSearch> {
        TODO("Not yet implemented: search")
    }

    override suspend fun refresh(track: Track): Track {
        val remoteTrack = api.getTrackSearch(getSource(track), track.tracking_url)
        track.copyPersonalFrom(remoteTrack)
        track.total_chapters = remoteTrack.total_chapters
        return track
    }

    override suspend fun login(username: String, password: String) {
        saveCredentials("user", "pass")
    }

    // [Tracker].isLogged works by checking that credentials are saved.
    // By saving dummy, unused credentials, we can activate the tracker simply by login/logout
    override fun loginNoop() {
        saveCredentials("user", "pass")
    }

    override fun getAcceptedSources() = listOf(
        4508733312114627536L, // Komga
        8074481155021144106L, // Komga (2)
        5132811728275817394L, // Komga (3)
    )

    override suspend fun match(manga: Manga): TrackSearch? =
        try {
            api.getTrackSearch(getSource(manga.source), manga.url)
        } catch (_: Exception) {
            null
        }

    override suspend fun isTrackFrom(track: DomainTrack, manga: Manga, source: Source?): Boolean =
        track.trackerId == id &&
            track.remoteUrl.komgaPath()?.let { it == manga.url.komgaPath() } == true &&
            source?.let { accept(it) } == true

    override suspend fun migrateTrack(
        track: DomainTrack,
        manga: Manga,
        oldSource: Source?,
        newSource: Source,
    ): DomainTrack? =
        if (accept(newSource) && manga.url.komgaPath() != null) {
            track.copy(remoteUrl = manga.url)
        } else {
            null
        }

    override suspend fun updateUserConfig() = Unit

    private suspend fun getSource(track: Track): HttpSource = getSource(getManga.value.await(track.manga_id)!!.source)

    // Requests go through the source so they carry the extension's authentication
    private suspend fun getSource(sourceId: Long): HttpSource =
        sourceManager.value.get(sourceId) as? HttpSource ?: throw Exception("Komga extension not installed")
}
