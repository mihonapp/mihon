package tachiyomi.domain.chapter.model

import kotlinx.serialization.json.JsonObject
import mihon.core.common.MangaOrdinal
import mihon.core.common.extensions.EMPTY
import kotlin.time.Instant

data class Chapter(
    val id: Long,
    val mangaId: Long,
    val read: Boolean,
    val bookmark: Boolean,
    val lastPageRead: Int,
    val dateFetch: Instant,
    val sourceOrder: Long,
    val url: String,
    val name: String,
    val dateUpload: Instant?,
    val volume: MangaOrdinal?,
    val number: MangaOrdinal?,
    val scanlators: List<String>,
    val language: String?,
    val contentAccess: ContentAccess,
    val note: String?,
    val thumbnail: ChapterThumbnail?,
    val stats: ChapterStats,
    val hasMusic: Boolean,
    val memo: JsonObject,
) {
    val chapterNumber: Double
        get() = number?.value ?: -1.0

    val scanlator: String?
        get() = scanlators.toScanlator()

    val isRecognizedNumber: Boolean
        get() = chapterNumber >= 0f

    companion object {
        /** Volume, then number. Chapters without a volume are last, because newer ones often have none yet. */
        val naturalSort: Comparator<Chapter> = compareBy(nullsLast(), Chapter::volume).thenBy(Chapter::number)

        fun create() = Chapter(
            id = -1,
            mangaId = -1,
            read = false,
            bookmark = false,
            lastPageRead = 0,
            dateFetch = Instant.fromEpochMilliseconds(0),
            sourceOrder = 0,
            url = "",
            name = "",
            dateUpload = null,
            volume = null,
            number = null,
            scanlators = emptyList(),
            language = null,
            contentAccess = ContentAccess.Open,
            note = null,
            thumbnail = null,
            stats = ChapterStats(),
            hasMusic = false,
            memo = JsonObject.EMPTY,
        )
    }
}

fun List<String>.toScanlator(): String? = joinToString().ifEmpty { null }
