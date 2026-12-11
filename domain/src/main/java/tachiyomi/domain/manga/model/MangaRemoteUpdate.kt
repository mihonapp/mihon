package tachiyomi.domain.manga.model

import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.json.JsonObject
import kotlin.time.Instant

data class MangaRemoteUpdate(
    val id: Long,
    val title: String?,
    val author: String?,
    val artist: String?,
    val description: String?,
    val genre: List<String>?,
    val status: MangaStatus,
    val thumbnailUrl: String?,
    val altTitles: List<String>,
    val banner: String?,
    val language: String?,
    val originalLanguage: String?,
    val contentRating: ContentRating?,
    val rating: MangaRating?,
    val preferredReadingMode: PreferredReadingMode?,
    val externalLinks: List<ExternalLink>,
    val extraInfo: List<ExtraInfo>,
    val trackers: Map<MangaTracker, String>,
    val stats: MangaStats,
    val updateStrategy: UpdateStrategy,
    val memo: JsonObject,
    val initialized: Boolean,
    val coverLastModified: Instant?,
)
