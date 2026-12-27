package mihon.domain.sync.model

import tachiyomi.domain.backup.model.RestoredHistory
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.model.Track
import kotlin.time.Instant

/**
 * An entry as another device published it, with what the sync needs on top of a backup to merge it
 * into the library here instead of only adding to it.
 */
data class SyncedManga(
    val manga: Manga,
    val chapters: List<SyncedChapter>,
    /**
     * The categories the entry belongs to over there, or null to leave its categories here as they
     * are: a payload whose categories cannot be resolved on this device says nothing about them.
     */
    val categoryIds: List<Long>?,
    val history: List<RestoredHistory>,
    val tracks: List<Track>,
    val excludedScanlators: List<String>,
    /** When the entry last joined or left the library over there, in seconds. */
    val favoriteChangedAt: Long,
    /** When that device last refreshed the chapter list from the source, if it ever did. */
    val chapterListAt: Instant?,
    /** What both devices last agreed on, or null when they never did. */
    val base: SyncedChoices? = null,
)

/**
 * The choices of an entry that carry no time of their own. Comparing both sides to the last ones they
 * agreed on is the only way to tell which side changed one.
 */
data class SyncedChoices(
    val viewerFlags: Long,
    val chapterFlags: Long,
    val notes: String,
    /** Null when the categories of that time can't be resolved here. */
    val categoryIds: Set<Long>?,
    val excludedScanlators: Set<String>,
    /** The remote id each tracker was bound to. */
    val trackers: Map<Long, Long>,
)

data class SyncedChapter(
    val chapter: Chapter,
    /** When the reading state was decided over there, in seconds. */
    val readChangedAt: Long,
)
