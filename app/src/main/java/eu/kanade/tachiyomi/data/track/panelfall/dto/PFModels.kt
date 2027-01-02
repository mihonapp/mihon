package eu.kanade.tachiyomi.data.track.panelfall.dto

import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.data.track.panelfall.toStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Shapes from https://panelfall.com/developers (API v1)

@Serializable
data class PFToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String,
)

@Serializable
data class PFUser(
    val id: String,
    val username: String? = null,
)

@Serializable
data class PFSearchResponse(val results: List<PFSeries>)

@Serializable
data class PFSeriesResponse(val series: PFSeries)

@Serializable
data class PFSeries(
    val id: String,
    val number: Long? = null,
    val url: String,
    val title: String,
    val type: String? = null,
    val status: String? = null,
    val year: Int? = null,
    val chapters: Int? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    val description: String? = null,
) {
    fun toTrackSearch(trackerId: Long): TrackSearch? {
        val n = number ?: return null
        return TrackSearch.create(trackerId).apply {
            remote_id = n
            title = this@PFSeries.title
            // this@PFSeries: TrackSearch has its own status, title, etc.
            tracking_url = this@PFSeries.url
            summary = this@PFSeries.description.orEmpty()
            cover_url = this@PFSeries.coverUrl.orEmpty()
            start_date = this@PFSeries.year?.toString().orEmpty()
            total_chapters = (this@PFSeries.chapters ?: 0).toLong()
            publishing_status = this@PFSeries.status.orEmpty().replaceFirstChar(Char::uppercase)
            publishing_type = this@PFSeries.type.orEmpty().replaceFirstChar(Char::uppercase)
        }
    }
}

@Serializable
data class PFEntryResponse(val entry: PFEntry)

@Serializable
data class PFEntry(
    val shelf: String? = null,
    val chapter: Int = 0,
    val score: Int? = null,
) {
    fun applyTo(track: Track) {
        track.status = shelf.toStatus()
        track.last_chapter_read = chapter.toDouble()
        track.score = (score ?: 0).toDouble()
    }

    fun toTrack(trackerId: Long, from: Track): Track = Track.create(trackerId).apply {
        remote_id = from.remote_id
        title = from.title
        tracking_url = from.tracking_url
        total_chapters = from.total_chapters
        applyTo(this)
    }
}
