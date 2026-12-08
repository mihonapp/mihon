package mihon.domain.discover

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.chapter.model.Chapter
import kotlin.math.floor

/** Whether a manga's chapters show as a grid of numbers instead of a list. */
fun chapterGridPreference(preferenceStore: PreferenceStore): Preference<Boolean> {
    return preferenceStore.getBoolean("desktop_chapter_grid", false)
}

/**
 * A number finds that chapter (and, for a whole number, its parts such as 12.5); any other text is looked up in
 * the name and scanlator.
 */
fun List<Chapter>.matchingSearch(query: String): List<Chapter> {
    val text = query.trim().foldedForSearch()
    if (text.isEmpty()) return this
    val wantedNumber = text.replace(',', '.').toDoubleOrNull()

    return filter { chapter ->
        if (wantedNumber != null && chapter.isRecognizedNumber) {
            val isWholeNumber = wantedNumber == floor(wantedNumber)
            val compared = if (isWholeNumber) floor(chapter.chapterNumber) else chapter.chapterNumber
            compared == wantedNumber
        } else {
            text in chapter.name.foldedForSearch() ||
                text in chapter.scanlator.orEmpty().foldedForSearch()
        }
    }
}
