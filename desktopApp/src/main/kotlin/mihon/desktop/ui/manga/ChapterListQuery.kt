package mihon.desktop.ui.manga

import mihon.domain.discover.foldedForSearch
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterRecognition
import kotlin.math.floor

enum class ChapterSort(val label: String) {
    NewestFirst("Mais novos primeiro"),
    OldestFirst("Mais antigos primeiro"),
    UploadDate("Data de envio"),
    UnreadFirst("Não lidos primeiro"),
}

fun chapterSortPreference(preferenceStore: PreferenceStore): Preference<ChapterSort> {
    return preferenceStore.getEnum("desktop_chapter_sort", ChapterSort.NewestFirst)
}

fun chapterGridPreference(preferenceStore: PreferenceStore): Preference<Boolean> {
    return preferenceStore.getBoolean("desktop_chapter_grid", false)
}

/**
 * The chapter as listed on screen: some sources repeat the label ("Capítulo 0: Capítulo 0.01") and give no number,
 * which search and the grid need.
 */
fun Chapter.forBrowsing(mangaTitle: String): Chapter {
    val label = name.substringBefore(' ')
    val afterColon = name.substringAfter(": ", missingDelimiterValue = "")
    val shortName = if (afterColon.startsWith("$label ")) afterColon else name
    return copy(
        name = shortName,
        chapterNumber = ChapterRecognition.parseChapterNumber(mangaTitle, shortName, chapterNumber),
    )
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

// Sources list the newest chapter first, so a higher source order means an older chapter.
fun List<Chapter>.sortedFor(sort: ChapterSort): List<Chapter> {
    return when (sort) {
        ChapterSort.NewestFirst -> sortedBy { it.sourceOrder }
        ChapterSort.OldestFirst -> sortedByDescending { it.sourceOrder }
        ChapterSort.UploadDate -> sortedByDescending { it.dateUpload?.toEpochMilliseconds() ?: Long.MIN_VALUE }
        ChapterSort.UnreadFirst -> sortedWith(compareBy<Chapter> { it.read }.thenByDescending { it.sourceOrder })
    }
}
