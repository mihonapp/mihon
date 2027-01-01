package eu.kanade.domain.track.model

import eu.kanade.tachiyomi.data.track.Tracker
import tachiyomi.domain.chapter.model.ReadingProgress
import tachiyomi.domain.track.model.Track
import kotlin.math.floor

fun ReadingProgress.hasNewVolume(track: Track, tracker: Tracker): Boolean {
    return tracker.supportsVolumes &&
        isNewer(volume ?: 0.0, track.lastReadVolume, tracker.supportsFractionalVolumes)
}

fun ReadingProgress.hasNewChapter(track: Track, tracker: Tracker): Boolean {
    return isNewer(number ?: 0.0, track.lastReadChapter, tracker.supportsFractionalChapters)
}

private fun isNewer(progress: Double, lastProgress: Double, supportsFractions: Boolean): Boolean {
    if (supportsFractions || lastProgress == 0.0) return progress > lastProgress
    return floor(progress) > lastProgress
}
