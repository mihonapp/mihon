package tachiyomi.data

import app.cash.sqldelight.ColumnAdapter
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import mihon.core.common.MangaOrdinal
import mihon.core.common.extensions.toByteArray
import mihon.core.common.extensions.toJsonObject
import tachiyomi.domain.chapter.model.ChapterStats
import tachiyomi.domain.chapter.model.ChapterThumbnail
import tachiyomi.domain.manga.model.ContentRating
import tachiyomi.domain.manga.model.ExternalLink
import tachiyomi.domain.manga.model.ExtraInfo
import tachiyomi.domain.manga.model.MangaRating
import tachiyomi.domain.manga.model.MangaStats
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Instant

private val json = Json { ignoreUnknownKeys = true }

object InstantColumnAdapter : ColumnAdapter<Instant, Long> {
    override fun decode(databaseValue: Long): Instant = Instant.fromEpochMilliseconds(databaseValue)
    override fun encode(value: Instant): Long = value.toEpochMilliseconds()
}

object LocalDateColumnAdapter : ColumnAdapter<LocalDate, Long> {
    override fun decode(databaseValue: Long): LocalDate = LocalDate.fromEpochDays(databaseValue)
    override fun encode(value: LocalDate): Long = value.toEpochDays()
}

object TrackDateColumnAdapter : ColumnAdapter<TrackDate, String> {
    override fun decode(databaseValue: String): TrackDate = TrackDate.parse(databaseValue)
    override fun encode(value: TrackDate): String = value.toString()
}

object StringListColumnAdapter : ColumnAdapter<List<String>, String> {
    override fun decode(databaseValue: String): List<String> = if (databaseValue.isEmpty()) {
        emptyList()
    } else {
        json.decodeFromString(databaseValue)
    }
    override fun encode(value: List<String>): String = json.encodeToString(value)
}

object UpdateStrategyColumnAdapter : ColumnAdapter<UpdateStrategy, Long> {
    override fun decode(databaseValue: Long): UpdateStrategy =
        UpdateStrategy.entries.getOrElse(databaseValue.toInt()) { UpdateStrategy.ALWAYS_UPDATE }

    override fun encode(value: UpdateStrategy): Long = value.ordinal.toLong()
}

object ContentRatingColumnAdapter : ColumnAdapter<ContentRating, Long> {
    override fun decode(databaseValue: Long): ContentRating =
        ContentRating.fromCode(databaseValue.toInt()) ?: ContentRating.Everyone

    override fun encode(value: ContentRating): Long = value.code.toLong()
}

object MangaStatusColumnAdapter : ColumnAdapter<MangaStatus, Long> {
    override fun decode(databaseValue: Long): MangaStatus = MangaStatus.fromCode(databaseValue.toInt())
    override fun encode(value: MangaStatus): Long = value.code.toLong()
}

object ExternalLinksColumnAdapter : ColumnAdapter<List<ExternalLink>, String> {
    override fun decode(databaseValue: String): List<ExternalLink> = json.decodeFromString(databaseValue)
    override fun encode(value: List<ExternalLink>): String = json.encodeToString(value)
}

object ExtraInfoColumnAdapter : ColumnAdapter<List<ExtraInfo>, String> {
    override fun decode(databaseValue: String): List<ExtraInfo> = json.decodeFromString(databaseValue)
    override fun encode(value: List<ExtraInfo>): String = json.encodeToString(value)
}

object MangaTrackersColumnAdapter : ColumnAdapter<Map<MangaTracker, String>, String> {
    override fun decode(databaseValue: String): Map<MangaTracker, String> =
        json.decodeFromString<Map<String, String>>(databaseValue)
            .mapNotNull { (key, id) -> MangaTracker.fromKey(key)?.let { it to id } }
            .toMap()

    override fun encode(value: Map<MangaTracker, String>): String = json.encodeToString(value.mapKeys { it.key.key })
}

object MangaStatsColumnAdapter : ColumnAdapter<MangaStats, String> {
    override fun decode(databaseValue: String): MangaStats = json.decodeFromString(databaseValue)
    override fun encode(value: MangaStats): String = json.encodeToString(value)
}

object MangaOrdinalColumnAdapter : ColumnAdapter<MangaOrdinal, String> {
    override fun decode(databaseValue: String): MangaOrdinal = MangaOrdinal.parse(databaseValue)
    override fun encode(value: MangaOrdinal): String = value.toString()
}

object ChapterStatsColumnAdapter : ColumnAdapter<ChapterStats, String> {
    override fun decode(databaseValue: String): ChapterStats = json.decodeFromString(databaseValue)
    override fun encode(value: ChapterStats): String = json.encodeToString(value)
}

object MangaRatingColumnAdapter : ColumnAdapter<MangaRating, String> {
    override fun decode(databaseValue: String): MangaRating = json.decodeFromString(databaseValue)
    override fun encode(value: MangaRating): String = json.encodeToString(value)
}

object ChapterThumbnailColumnAdapter : ColumnAdapter<ChapterThumbnail, String> {
    override fun decode(databaseValue: String): ChapterThumbnail = json.decodeFromString(databaseValue)
    override fun encode(value: ChapterThumbnail): String = json.encodeToString(value)
}

object MemoColumnAdapter : ColumnAdapter<JsonObject, ByteArray> {
    override fun decode(databaseValue: ByteArray): JsonObject = databaseValue.toJsonObject()
    override fun encode(value: JsonObject): ByteArray = value.toByteArray()
}

// SQLite has one integer type, so a column holding a value that cannot exceed Int range narrows
// here rather than at every call site that reads or writes it.
object IntColumnAdapter : ColumnAdapter<Int, Long> {
    override fun decode(databaseValue: Long): Int = databaseValue.toInt()
    override fun encode(value: Int): Long = value.toLong()
}
