package eu.kanade.domain.track.model

import eu.kanade.tachiyomi.data.track.Tracker
import tachiyomi.domain.chapter.model.ReadingProgress
import tachiyomi.domain.track.model.Track
import kotlin.math.floor

data class TrackProgressUpdate(
    val track: Track,
    val hasNewProgress: Boolean,
    val isCompleting: Boolean,
)

fun ReadingProgress.hasNewVolume(track: Track, tracker: Tracker): Boolean {
    return tracker.supportsVolumes &&
        isNewer(volume ?: 0.0, track.lastReadVolume, tracker.supportsFractionalVolumes)
}

fun ReadingProgress.hasNewChapter(track: Track, tracker: Tracker): Boolean {
    return isNewer(number ?: 0.0, track.lastReadChapter, tracker.supportsFractionalChapters)
}

fun Track.applyProgress(progress: ReadingProgress, tracker: Tracker): TrackProgressUpdate {
    val hasNewVolume = progress.hasNewVolume(this, tracker)
    val hasNewChapter = progress.hasNewChapter(this, tracker)
    val nextVolume = if (hasNewVolume) progress.volume ?: lastReadVolume else lastReadVolume
    val nextChapter = if (hasNewChapter) progress.number ?: lastReadChapter else lastReadChapter
    val didRead = hasNewChapter || (nextChapter == 0.0 && hasNewVolume)
    val isCompleting = (hasNewChapter && totalChapters > 0 && nextChapter.toLong() == totalChapters) ||
        (hasNewVolume && totalVolumes > 0 && nextChapter == 0.0 && nextVolume.toLong() == totalVolumes)
    val nextStatus = when {
        status == tracker.getCompletionStatus() -> status
        isCompleting -> tracker.getCompletionStatus()
        didRead && status != tracker.getRereadingStatus() -> tracker.getReadingStatus()
        else -> status
    }
    val updated = copy(
        lastReadVolume = if (isCompleting && tracker.supportsVolumes && totalVolumes > 0) {
            maxOf(nextVolume, totalVolumes.toDouble())
        } else {
            nextVolume
        },
        lastReadChapter = if (isCompleting && totalChapters > 0) {
            maxOf(nextChapter, totalChapters.toDouble())
        } else {
            nextChapter
        },
        status = nextStatus,
    )
    return TrackProgressUpdate(
        track = updated,
        hasNewProgress = hasNewVolume || hasNewChapter,
        isCompleting = isCompleting,
    )
}

private fun isNewer(progress: Double, lastProgress: Double, supportsFractions: Boolean): Boolean {
    if (supportsFractions || lastProgress == 0.0) return progress > lastProgress
    return floor(progress) > lastProgress
}
