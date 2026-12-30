package eu.kanade.tachiyomi.data.track

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.track.anilist.Anilist
import eu.kanade.tachiyomi.data.track.bangumi.Bangumi
import eu.kanade.tachiyomi.data.track.comick.Comick
import eu.kanade.tachiyomi.data.track.extension.ExtensionTracker
import eu.kanade.tachiyomi.data.track.hikka.Hikka
import eu.kanade.tachiyomi.data.track.kavita.Kavita
import eu.kanade.tachiyomi.data.track.kitsu.Kitsu
import eu.kanade.tachiyomi.data.track.komga.Komga
import eu.kanade.tachiyomi.data.track.mangabaka.MangaBaka
import eu.kanade.tachiyomi.data.track.mangaupdates.MangaUpdates
import eu.kanade.tachiyomi.data.track.myanimelist.MyAnimeList
import eu.kanade.tachiyomi.data.track.shikimori.Shikimori
import eu.kanade.tachiyomi.data.track.suwayomi.Suwayomi
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.flow.combine
import tachiyomi.domain.track.model.Track

@Inject
@SingleIn(AppScope::class)
class TrackerManager(
    val myAnimeList: MyAnimeList,
    val aniList: Anilist,
    val kitsu: Kitsu,
    val shikimori: Shikimori,
    val bangumi: Bangumi,
    val komga: Komga,
    val mangaUpdates: MangaUpdates,
    val kavita: Kavita,
    val suwayomi: Suwayomi,
    val hikka: Hikka,
    val mangaBaka: MangaBaka,
    val comick: Comick,
    val extensionTracker: ExtensionTracker,
) {

    val trackers = listOf(
        mangaBaka,
        myAnimeList,
        aniList,
        kitsu,
        shikimori,
        bangumi,
        komga,
        mangaUpdates,
        kavita,
        suwayomi,
        hikka,
        comick,
        extensionTracker,
    )

    fun loggedInTrackers() = trackers.filter { it.isLoggedIn }

    /**
     * The logged in trackers for an entry of the [source], tracked by [tracks].
     *
     * Only one enhanced tracker syncs an entry: the one it's already tracked by, or else its extension.
     */
    suspend fun loggedInTrackers(source: Source, tracks: List<Track>): List<Tracker> {
        val loggedInTrackers = loggedInTrackers()
        val supportedEnhancedTrackers = loggedInTrackers.filter { it is EnhancedTracker && it.accept(source) }
        val enhancedTracker = supportedEnhancedTrackers.find { tracker -> tracks.any { it.trackerId == tracker.id } }
            ?: supportedEnhancedTrackers.find { it == extensionTracker }
            ?: supportedEnhancedTrackers.firstOrNull()
        return loggedInTrackers.filter { it !is EnhancedTracker || it == enhancedTracker }
    }

    fun loggedInTrackersFlow() = combine(trackers.map { it.isLoggedInFlow }) {
        it.mapIndexedNotNull { index, isLoggedIn ->
            if (isLoggedIn) trackers[index] else null
        }
    }

    fun get(id: Long) = trackers.find { it.id == id }

    fun getAll(ids: Set<Long>) = trackers.filter { it.id in ids }
}
