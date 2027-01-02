package tachiyomi.domain.chapter.service

import tachiyomi.domain.chapter.model.Chapter
import kotlin.math.floor

fun List<Double>.missingChaptersCount(): Int {
    if (this.isEmpty()) {
        return 0
    }

    val chapters = this
        // Ignore unknown or negative chapter numbers
        .filterNot { it < 0.0 }
        // Convert to integers, as we cannot check if 16.5 is missing
        .map(Double::toInt)
        // Only keep unique chapters so that -1 or 16 are not counted multiple times
        .distinct()
        .sorted()

    if (chapters.isEmpty()) {
        return 0
    }

    var missingChaptersCount = 0
    var previousChapter = 0 // The actual chapter number, not the array index

    // We go from 0 to lastChapter - Make sure to use the current index instead of the value
    for (i in chapters.indices) {
        val currentChapter = chapters[i]
        if (currentChapter > previousChapter + 1) {
            // Add the amount of missing chapters
            missingChaptersCount += currentChapter - previousChapter - 1
        }
        previousChapter = currentChapter
    }

    return missingChaptersCount
}

data class MissingCounts(
    val volumes: Int = 0,
    val chapters: Int = 0,
)

data class ChapterGap(
    val count: Int,
    val isVolume: Boolean = false,
)

fun List<Chapter>.missingCounts(): MissingCounts {
    if (isEmpty()) return MissingCounts()
    val hasVolumeOnly = any { it.number == null && it.volume != null }
    val hasNumbered = any { it.number != null }
    if (!hasVolumeOnly) {
        return MissingCounts(chapters = mapNotNull { it.number?.value }.missingChaptersCount())
    }
    if (!hasNumbered) {
        return MissingCounts(volumes = mapNotNull { it.volume?.value }.missingChaptersCount())
    }

    val sorted = filter { it.volume != null || it.number != null }.sortedWith(Chapter.naturalSort)
    if (sorted.isEmpty()) return MissingCounts()
    var volumes = 0
    var chapters = 0
    val first = sorted.first()
    val firstOrdinal = first.number ?: first.volume
    if (firstOrdinal != null) {
        val leading = (floor(firstOrdinal.value).toInt() - 1).coerceAtLeast(0)
        if (first.number == null) volumes += leading else chapters += leading
    }
    for (i in 1 until sorted.size) {
        val gap = calculateChapterGapInfo(sorted[i], sorted[i - 1])
        if (gap.count > 0) {
            if (gap.isVolume) volumes += gap.count else chapters += gap.count
        }
    }
    return MissingCounts(volumes = volumes, chapters = chapters)
}

fun calculateChapterGapInfo(higherChapter: Chapter?, lowerChapter: Chapter?): ChapterGap {
    if (higherChapter == null || lowerChapter == null) return ChapterGap(0)
    val higherNumber = higherChapter.number
    val lowerNumber = lowerChapter.number
    if (higherNumber != null && lowerNumber != null) {
        return ChapterGap(calculateChapterGap(higherNumber.value, lowerNumber.value))
    }
    val higherVolume = higherChapter.volume ?: return ChapterGap(0)
    val lowerVolume = lowerChapter.volume ?: return ChapterGap(0)
    return ChapterGap(calculateChapterGap(higherVolume.value, lowerVolume.value), isVolume = true)
}

fun calculateChapterGap(higherChapter: Chapter?, lowerChapter: Chapter?): Int {
    return calculateChapterGapInfo(higherChapter, lowerChapter).count
}

fun calculateChapterGap(higherChapterNumber: Double, lowerChapterNumber: Double): Int {
    if (higherChapterNumber < 0.0 || lowerChapterNumber < 0.0) return 0
    return floor(higherChapterNumber).toInt() - floor(lowerChapterNumber).toInt() - 1
}
