package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.source.Source
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.model.Track

/**
 * A tracker that will never prompt the user to manually bind an entry.
 * It is expected that such tracker can only work with specific sources and unique IDs.
 */
interface EnhancedTracker {

    /**
     * This tracker will only work with the sources that are accepted by this filter function.
     */
    suspend fun accept(source: Source): Boolean {
        return source.id in getAcceptedSources()
    }

    /**
     * IDs of the sources that this tracker is compatible with.
     */
    fun getAcceptedSources(): List<Long>

    fun loginNoop()

    /**
     * Similar to [Tracker].search, but only returns zero or one match.
     */
    suspend fun match(manga: Manga): TrackSearch?

    /**
     * Checks whether the provided source/track/manga triplet is from this [Tracker]
     */
    suspend fun isTrackFrom(track: Track, manga: Manga, source: Source?): Boolean

    /**
     * Migrates the given track for the manga from the oldSource to the newSource, if possible
     */
    suspend fun migrateTrack(track: Track, manga: Manga, oldSource: Source?, newSource: Source): Track?
}
