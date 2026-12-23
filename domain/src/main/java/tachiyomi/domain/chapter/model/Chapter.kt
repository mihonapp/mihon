package tachiyomi.domain.chapter.model

import kotlinx.serialization.json.JsonObject
import mihon.core.common.extensions.EMPTY
import tachiyomi.domain.chapter.service.ChapterRecognition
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
    val volume: String?,
    val number: String?,
    val scanlators: List<String>,
    val language: String?,
    val contentAccess: ContentAccess,
    val note: String?,
    val thumbnail: ChapterThumbnail?,
    val stats: ChapterStats,
    val hasMusic: Boolean,
    val memo: JsonObject,
) {
    /** [number] as a double, -1 when unknown, for code that doesn't handle [number] yet. */
    val chapterNumber: Double = number.toChapterNumber()

    val volumeNumber: Double?
        get() = volume?.toChapterNumber()

    val scanlator: String?
        get() = scanlators.toScanlator()

    val isRecognizedNumber: Boolean
        get() = chapterNumber >= 0f

    /** Whether [other] is the same volume and chapter. A missing volume matches any, since sources often omit it. */
    fun isDuplicateOf(other: Chapter): Boolean {
        if (!isRecognizedNumber || chapterNumber != other.chapterNumber) return false
        return volume == null || other.volume == null || volumeNumber == other.volumeNumber
    }

    fun copyFrom(other: Chapter): Chapter {
        return copy(
            name = other.name,
            url = other.url,
            dateUpload = other.dateUpload,
            volume = other.volume,
            number = other.number,
            scanlators = other.scanlators,
            language = other.language,
            contentAccess = other.contentAccess,
            note = other.note,
            thumbnail = other.thumbnail,
            stats = other.stats,
            hasMusic = other.hasMusic,
        )
    }

    companion object {
        const val NAN = "nan"

        val numberPattern = Regex("""-?\d+(?:\.\d+)?[a-z]?""")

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
            volume = NAN,
            number = NAN,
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

fun String?.toChapterNumber(): Double {
    return this?.takeIf(Chapter.numberPattern::matches)?.let(ChapterRecognition::toDouble) ?: -1.0
}

fun List<String>.toScanlator(): String? = joinToString().ifEmpty { null }
