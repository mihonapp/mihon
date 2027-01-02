package tachiyomi.domain.track.model

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: Long,
    val mangaId: Long,
    val trackerId: Long,
    val remoteId: Long,
    val libraryId: Long?,
    val title: String,
    val lastReadVolume: Double,
    val lastReadChapter: Double,
    val totalVolumes: Long,
    val totalChapters: Long,
    val status: Long,
    val score: Double,
    val remoteUrl: String,
    val startDate: TrackDate?,
    val finishDate: TrackDate?,
    val private: Boolean,
)
