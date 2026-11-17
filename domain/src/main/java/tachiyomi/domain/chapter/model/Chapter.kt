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
    val scanlator: String?,
    val note: String?,
    val memo: JsonObject,
) {
    /** [number] as a double, -1 when unknown, for code that doesn't handle [number] yet. */
    val chapterNumber: Double = number.toChapterNumber()

    val isRecognizedNumber: Boolean
        get() = chapterNumber >= 0f

    fun copyFrom(other: Chapter): Chapter {
        return copy(
            name = other.name,
            url = other.url,
            dateUpload = other.dateUpload,
            volume = other.volume,
            number = other.number,
            scanlator = other.scanlator?.trim().orEmpty(),
            note = other.note,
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
            scanlator = "",
            note = null,
            memo = JsonObject.EMPTY,
        )
    }
}

fun String?.toChapterNumber(): Double {
    return this?.takeIf(Chapter.numberPattern::matches)?.let(ChapterRecognition::toDouble) ?: -1.0
}
