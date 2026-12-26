package eu.kanade.tachiyomi.util.chapter

import tachiyomi.domain.chapter.model.Chapter

/**
 * Returns a copy of the list with duplicate chapters removed. Chapters without a recognized number aren't duplicates
 * of each other, so they're all kept.
 */
fun List<Chapter>.removeDuplicates(currentChapter: Chapter): List<Chapter> {
    val chaptersByNumber = filter { it.isRecognizedNumber }.groupBy { it.chapterNumber }
    return mapNotNull { chapter ->
        if (!chapter.isRecognizedNumber) return@mapNotNull chapter
        val chapters = chaptersByNumber.getValue(chapter.chapterNumber)
        // Each number is kept once, in the place of its first chapter
        if (chapter !== chapters.first()) return@mapNotNull null
        chapters.find { it.id == currentChapter.id }
            ?: chapters.find { it.scanlator == currentChapter.scanlator }
            ?: chapters.first()
    }
}
