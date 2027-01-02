package tachiyomi.domain.chapter.model

import kotlinx.serialization.json.JsonObject
import mihon.core.common.MangaOrdinal
import kotlin.time.Instant

data class ChapterRemoteUpdate(
    val id: Long,
    val url: String,
    val name: String,
    val volume: MangaOrdinal?,
    val number: MangaOrdinal?,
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
    val dateFetch: Instant?,
)
