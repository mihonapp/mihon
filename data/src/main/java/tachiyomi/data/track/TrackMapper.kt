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
        lastChapterRead: Double,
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
        lastChapterRead = lastChapterRead,
        totalChapters = totalChapters,
        status = status,
        score = score,
        remoteUrl = remoteUrl,
        startDate = startDate,
        finishDate = finishDate,
        private = private,
    )
}
