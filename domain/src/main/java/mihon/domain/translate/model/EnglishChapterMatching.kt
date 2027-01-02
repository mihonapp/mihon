package mihon.domain.translate.model

import tachiyomi.domain.chapter.model.Chapter

/** Finds the chapter with the number of [original] among these English ones, whose volumes can be numbered differently. */
fun List<Chapter>.findSameChapter(original: Chapter): Chapter? {
    if (original.number == null) return null
    return filter { it.number == original.number && it.isEnglish && !it.contentAccess.isLockedAt() }
        .maxByOrNull { it.isDuplicateOf(original) }
}

private val Chapter.isEnglish: Boolean
    get() = language.let { it == null || isEnglishLanguage(it) }

fun isEnglishLanguage(language: String): Boolean = language.substringBefore('-').equals("en", ignoreCase = true)
