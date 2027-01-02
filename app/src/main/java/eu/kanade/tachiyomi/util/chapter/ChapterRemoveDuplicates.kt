package eu.kanade.tachiyomi.util.chapter

import mihon.core.common.MangaOrdinal
import tachiyomi.domain.chapter.model.Chapter

/**
 * Returns a copy of the list with duplicate chapters removed
 */
fun List<Chapter>.removeDuplicates(
    currentChapter: Chapter,
    isReadable: (Chapter) -> Boolean,
): List<Chapter> {
    val groups = mutableListOf<MutableList<Chapter>>()
    val groupsByNumber = mutableMapOf<MangaOrdinal, MutableList<MutableList<Chapter>>>()
    forEach { chapter ->
        val number = chapter.number
        if (number == null) {
            groups += mutableListOf(chapter)
            return@forEach
        }
        val candidates = groupsByNumber.getOrPut(number) { mutableListOf() }
        val group = candidates.find { members -> members.all { it.isDuplicateOf(chapter) } }
        if (group != null) {
            group += chapter
        } else {
            val newGroup = mutableListOf(chapter)
            groups += newGroup
            candidates += newGroup
        }
    }
    return groups.map { chapters ->
        val readable = chapters.filter(isReadable).ifEmpty { chapters }
        chapters.find { it.id == currentChapter.id }
            ?: readable.find { it.scanlator == currentChapter.scanlator }
            ?: readable.first()
    }
}
