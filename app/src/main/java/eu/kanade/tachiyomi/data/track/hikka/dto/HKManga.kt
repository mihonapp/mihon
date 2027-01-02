package eu.kanade.tachiyomi.data.track.hikka.dto

import eu.kanade.tachiyomi.data.track.hikka.HikkaApi
import eu.kanade.tachiyomi.data.track.hikka.stringToNumber
import eu.kanade.tachiyomi.data.track.hikka.toTrackDate
import eu.kanade.tachiyomi.data.track.hikka.toTrackStatus
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.util.lang.toLocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class HKManga(
    @SerialName("data_type")
    val dataType: String,
    @SerialName("title_original")
    val titleOriginal: String,
    @SerialName("media_type")
    val mediaType: String?,
    @SerialName("title_ua")
    val titleUa: String? = null,
    @SerialName("title_en")
    val titleEn: String? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    @SerialName("translated_ua")
    val translatedUa: Boolean,
    val status: String,
    val image: String,
    val year: Int? = null,
    @SerialName("scored_by")
    val scoredBy: Int,
    val score: Double,
    val slug: String,
    @SerialName("start_date")
    val startDate: Long? = null,
    val read: List<HKRead>? = emptyList(),
) {
    fun toTrack(trackerId: Long): TrackSearch {
        return TrackSearch.create(trackerId).apply {
            remote_id = stringToNumber(this@HKManga.slug)
            title = this@HKManga.titleUa ?: this@HKManga.titleEn ?: this@HKManga.titleOriginal
            total_volumes = this@HKManga.volumes?.toLong() ?: 0
            total_chapters = this@HKManga.chapters?.toLong() ?: 0
            cover_url = this@HKManga.image
            score = this@HKManga.score
            tracking_url = "${HikkaApi.BASE_URL}/manga/${this@HKManga.slug}"
            publishing_status = this@HKManga.status
            publishing_type = this@HKManga.mediaType?.replace("_", " ").orEmpty()

            startDate?.takeIf { it != 0L }?.let {
                // A date without a time, given as its midnight in UTC
                start_date = Instant.fromEpochSeconds(it).toLocalDate(TimeZone.UTC).toString()
            }

            val userProgress = read?.firstOrNull()
            if (userProgress != null) {
                status = toTrackStatus(userProgress.status)
                last_volume_read = userProgress.volumes.toDouble()
                last_chapter_read = userProgress.chapters.toDouble()
                score = userProgress.score.toDouble()
                started_reading_date = userProgress.startDate.toTrackDate()
                finished_reading_date = userProgress.endDate.toTrackDate()
            }
        }
    }
}
