package tachiyomi.domain.chapter.model

import kotlinx.serialization.json.JsonObject
import kotlin.time.Instant

data class ChapterRemoteUpdate(
    val id: Long,
    val name: String,
    val volume: String?,
    val number: String?,
    val scanlators: List<String>,
    val language: String?,
    val contentAccess: ContentAccess,
    val note: String?,
    val thumbnail: ChapterThumbnail?,
    val stats: ChapterStats,
    val hasMusic: Boolean,
    val dateUpload: Instant?,
    val sourceOrder: Long,
    val memo: JsonObject,
    /** A new fetch date, or null to keep the stored one. */
    val dateFetch: Instant? = null,
)
