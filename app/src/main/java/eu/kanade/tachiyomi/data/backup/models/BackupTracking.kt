package eu.kanade.tachiyomi.data.backup.models

import eu.kanade.tachiyomi.util.lang.toLocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import mihon.core.common.extensions.toEpochMillisOrZero
import mihon.core.common.extensions.toInstantOrNull
import tachiyomi.domain.track.model.Track
import tachiyomi.domain.track.model.TrackDate

@Serializable
data class BackupTracking(
    // in 1.x some of these values have different types or names
    @ProtoNumber(1) var syncId: Int,
    // LibraryId is not null in 1.x
    @ProtoNumber(2) var libraryId: Long,
    @Deprecated("Use mediaId instead", level = DeprecationLevel.WARNING)
    @ProtoNumber(3)
    var mediaIdInt: Int = 0,
    // trackingUrl is called mediaUrl in 1.x
    @ProtoNumber(4) var trackingUrl: String = "",
    @ProtoNumber(5) var title: String = "",
    // lastChapterRead is called last read, and it has been changed to a float in 1.x
    @ProtoNumber(6) var lastChapterRead: Float = 0F,
    @ProtoNumber(7) var totalChapters: Int = 0,
    @ProtoNumber(8) var score: Float = 0F,
    @ProtoNumber(9) var status: Int = 0,
    // startedReadingDate is called startReadTime in 1.x
    @ProtoNumber(10) var startedReadingDate: Long = 0,
    // finishedReadingDate is called endReadTime in 1.x
    @ProtoNumber(11) var finishedReadingDate: Long = 0,
    @ProtoNumber(12) var private: Boolean = false,
    @ProtoNumber(100) var mediaId: Long = 0,
    // Kept next to the reading dates above, which older versions read
    @ProtoNumber(101) var startDate: TrackDate? = null,
    @ProtoNumber(102) var finishDate: TrackDate? = null,
    @ProtoNumber(103) var lastVolumeRead: Double = 0.0,
    @ProtoNumber(104) var totalVolumes: Long = 0,
) {

    private fun Long.toTrackDate(timeZone: TimeZone): TrackDate? {
        val instant = toInstantOrNull() ?: return null
        return if (syncId in TRACKERS_KEEPING_TIMES) {
            TrackDate.Moment(instant)
        } else {
            TrackDate.Day(instant.toLocalDate(timeZone))
        }
    }

    @Suppress("DEPRECATION")
    fun getTrackImpl(timeZone: TimeZone): Track {
        return Track(
            id = -1,
            mangaId = -1,
            trackerId = this@BackupTracking.syncId.toLong(),
            remoteId = if (this@BackupTracking.mediaIdInt != 0) {
                this@BackupTracking.mediaIdInt.toLong()
            } else {
                this@BackupTracking.mediaId
            },
            libraryId = this@BackupTracking.libraryId,
            title = this@BackupTracking.title,
            lastReadVolume = this@BackupTracking.lastVolumeRead,
            lastReadChapter = this@BackupTracking.lastChapterRead.toDouble(),
            totalVolumes = this@BackupTracking.totalVolumes,
            totalChapters = this@BackupTracking.totalChapters.toLong(),
            score = this@BackupTracking.score.toDouble(),
            status = this@BackupTracking.status.toLong(),
            startDate = this@BackupTracking.startDate ?: startedReadingDate.toTrackDate(timeZone),
            finishDate = this@BackupTracking.finishDate ?: finishedReadingDate.toTrackDate(timeZone),
            remoteUrl = this@BackupTracking.trackingUrl,
            private = this@BackupTracking.private,
        )
    }
}

fun Track.toBackupTracking(timeZone: TimeZone) = BackupTracking(
    syncId = trackerId.toInt(),
    mediaId = remoteId,
    // forced not null so its compatible with 1.x backup system
    libraryId = libraryId ?: 0,
    title = title,
    lastVolumeRead = lastReadVolume,
    lastChapterRead = lastReadChapter.toFloat(),
    totalVolumes = totalVolumes,
    totalChapters = totalChapters.toInt(),
    score = score.toFloat(),
    status = status.toInt(),
    startedReadingDate = startDate?.toInstant(timeZone).toEpochMillisOrZero(),
    finishedReadingDate = finishDate?.toInstant(timeZone).toEpochMillisOrZero(),
    startDate = startDate,
    finishDate = finishDate,
    trackingUrl = remoteUrl,
    private = private,
)

// Kitsu and Hikka
private val TRACKERS_KEEPING_TIMES = setOf(3, 10)
