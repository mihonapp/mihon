package tachiyomi.data.track

import tachiyomi.domain.track.model.Track
import tachiyomi.domain.track.model.TrackDate

object TrackMapper {
    fun mapTrack(
        id: Long,
        mangaId: Long,
        trackerId: Long,
        remoteId: Long,
        remoteUrl: String,
        libraryId: Long?,
        title: String,
        lastReadVolume: Double,
        lastReadChapter: Double,
        totalVolumes: Long,
        totalChapters: Long,
        status: Long,
        score: Double,
        startDate: TrackDate?,
        finishDate: TrackDate?,
        private: Boolean,
    ): Track = Track(
        id = id,
        mangaId = mangaId,
        trackerId = trackerId,
        remoteId = remoteId,
        libraryId = libraryId,
        title = title,
        lastReadVolume = lastReadVolume,
        lastReadChapter = lastReadChapter,
        totalVolumes = totalVolumes,
        totalChapters = totalChapters,
        status = status,
        score = score,
        remoteUrl = remoteUrl,
        startDate = startDate,
        finishDate = finishDate,
        private = private,
    )
}
