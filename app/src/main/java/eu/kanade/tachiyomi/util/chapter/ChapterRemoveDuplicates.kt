package eu.kanade.tachiyomi.util.chapter

import tachiyomi.domain.chapter.model.Chapter

/**
 * Returns a copy of the list with duplicate chapters removed
 */
fun List<Chapter>.removeDuplicates(currentChapter: Chapter): List<Chapter> {
    val duplicateGroups = mutableListOf<MutableList<Chapter>>()
    val groupsByNumber = mutableMapOf<Double, MutableList<MutableList<Chapter>>>()
    forEach { chapter ->
        val sameNumberGroups = groupsByNumber.getOrPut(chapter.chapterNumber) { mutableListOf() }
        val group = sameNumberGroups.find { group -> group.all { it.isDuplicateOf(chapter) } }
        if (group != null) {
            group += chapter
        } else {
            val newGroup = mutableListOf(chapter)
            sameNumberGroups += newGroup
            duplicateGroups += newGroup
        }
    }
    return duplicateGroups.map { chapters ->
        chapters.find { it.id == currentChapter.id }
            ?: chapters.find { it.scanlator == currentChapter.scanlator }
            ?: chapters.first()
    }
}
