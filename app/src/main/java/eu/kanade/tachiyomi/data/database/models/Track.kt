@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.data.database.models

import tachiyomi.domain.track.model.TrackDate
import java.io.Serializable

interface Track : Serializable {

    var id: Long?

    var manga_id: Long

    var tracker_id: Long

    var remote_id: Long

    var library_id: Long?

    var title: String

    var last_volume_read: Double

    var last_chapter_read: Double

    var total_volumes: Long

    var total_chapters: Long

    var score: Double

    var status: Long

    var started_reading_date: TrackDate?

    var finished_reading_date: TrackDate?

    var tracking_url: String

    var private: Boolean

    fun copyPersonalFrom(other: Track, copyRemotePrivate: Boolean = true) {
        last_volume_read = other.last_volume_read
        last_chapter_read = other.last_chapter_read
        score = other.score
        status = other.status
        started_reading_date = other.started_reading_date
        finished_reading_date = other.finished_reading_date
        if (copyRemotePrivate) private = other.private
    }

    companion object {
        fun create(serviceId: Long): Track = TrackImpl().apply {
            tracker_id = serviceId
        }
    }
}
