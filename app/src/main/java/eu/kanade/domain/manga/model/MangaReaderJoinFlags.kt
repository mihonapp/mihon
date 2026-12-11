package eu.kanade.domain.manga.model

import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import tachiyomi.domain.manga.model.Manga

private const val JOIN_CONTINUOUS_BIT = 0x40L

private const val GAP_SHIFT = 7
private const val GAP_MASK = 0x7FL shl GAP_SHIFT

private const val BUFFER_BACK_SHIFT = 14
private const val BUFFER_BACK_MASK = 0xFL shl BUFFER_BACK_SHIFT

private const val BUFFER_FORWARD_SHIFT = 18
private const val BUFFER_FORWARD_MASK = 0xFL shl BUFFER_FORWARD_SHIFT

private const val DOWNLOAD_AHEAD_ENABLED_BIT = 1L shl 22

private const val DOWNLOAD_AHEAD_COUNT_SHIFT = 23
private const val DOWNLOAD_AHEAD_COUNT_MASK = 0x1FL shl DOWNLOAD_AHEAD_COUNT_SHIFT

fun Manga.chapterJoinMode(): ReaderPreferences.ChapterJoinMode {
    return if (viewerFlags and JOIN_CONTINUOUS_BIT != 0L) {
        ReaderPreferences.ChapterJoinMode.CONTINUOUS
    } else {
        ReaderPreferences.ChapterJoinMode.DEFAULT
    }
}

fun Manga.continuousChapterGapDp(defaults: ReaderPreferences): Int {
    val stored = ((viewerFlags and GAP_MASK) shr GAP_SHIFT).toInt()
    return stored.takeIf { it != 0 } ?: defaults.continuousChapterGap.get()
}

fun Manga.continuousJoinBufferBack(): Int {
    val stored = ((viewerFlags and BUFFER_BACK_MASK) shr BUFFER_BACK_SHIFT).toInt()
    return stored.takeIf { it != 0 }?.plus(ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MIN - 1)
        ?: ReaderPreferences.CONTINUOUS_JOIN_BUFFER_BACK_DEFAULT
}

fun Manga.continuousJoinBufferForward(): Int {
    val stored = ((viewerFlags and BUFFER_FORWARD_MASK) shr BUFFER_FORWARD_SHIFT).toInt()
    return stored.takeIf { it != 0 }?.plus(ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MIN - 1)
        ?: ReaderPreferences.CONTINUOUS_JOIN_BUFFER_FORWARD_DEFAULT
}

fun Manga.continuousDownloadAheadEnabled(): Boolean {
    return viewerFlags and DOWNLOAD_AHEAD_ENABLED_BIT != 0L
}

fun Manga.continuousDownloadAheadCount(): Int {
    val stored = ((viewerFlags and DOWNLOAD_AHEAD_COUNT_MASK) shr DOWNLOAD_AHEAD_COUNT_SHIFT).toInt()
    return stored.takeIf { it != 0 }?.plus(ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_MIN - 1)
        ?: ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_DEFAULT
}

fun Long.withChapterJoinMode(mode: ReaderPreferences.ChapterJoinMode): Long {
    return if (mode == ReaderPreferences.ChapterJoinMode.CONTINUOUS) {
        this or JOIN_CONTINUOUS_BIT
    } else {
        this and JOIN_CONTINUOUS_BIT.inv()
    }
}

fun Long.withContinuousChapterGapDp(gapDp: Int): Long {
    val encoded = gapDp.coerceIn(ReaderPreferences.CHAPTER_JOIN_GAP_MIN, ReaderPreferences.CHAPTER_JOIN_GAP_MAX)
    return (this and GAP_MASK.inv()) or (encoded.toLong() shl GAP_SHIFT)
}

fun Long.withContinuousJoinBufferBack(chapters: Int): Long {
    val encoded = encodeBufferChapters(chapters)
    return (this and BUFFER_BACK_MASK.inv()) or (encoded.toLong() shl BUFFER_BACK_SHIFT)
}

fun Long.withContinuousJoinBufferForward(chapters: Int): Long {
    val encoded = encodeBufferChapters(chapters)
    return (this and BUFFER_FORWARD_MASK.inv()) or (encoded.toLong() shl BUFFER_FORWARD_SHIFT)
}

fun Long.withContinuousDownloadAheadEnabled(enabled: Boolean): Long {
    return if (enabled) {
        this or DOWNLOAD_AHEAD_ENABLED_BIT
    } else {
        this and DOWNLOAD_AHEAD_ENABLED_BIT.inv()
    }
}

fun Long.withContinuousDownloadAheadCount(chapters: Int): Long {
    val encoded = encodeDownloadAheadChapters(chapters)
    return (this and DOWNLOAD_AHEAD_COUNT_MASK.inv()) or (encoded.toLong() shl DOWNLOAD_AHEAD_COUNT_SHIFT)
}

private fun encodeBufferChapters(chapters: Int): Int {
    val clamped = chapters.coerceIn(
        ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MIN,
        ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MAX,
    )
    return clamped - (ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MIN - 1)
}

private fun encodeDownloadAheadChapters(chapters: Int): Int {
    val clamped = chapters.coerceIn(
        ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_MIN,
        ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_MAX,
    )
    return clamped - (ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_MIN - 1)
}
