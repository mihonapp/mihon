package eu.kanade.domain.manga.model

import mihon.core.translation.TranslationModel
import tachiyomi.domain.manga.model.Manga

/** What was picked for this series alone in place of the translation settings, or null where nothing was. */
val Manga.translatePages: Boolean?
    get() = TranslationFlags.translatePages.keyOf(viewerFlags and TranslationFlags.TRANSLATE_PAGES_MASK)

val Manga.showTranslationStatus: Boolean?
    get() = TranslationFlags.showStatus.keyOf(viewerFlags and TranslationFlags.SHOW_STATUS_MASK)

val Manga.translationModel: TranslationModel?
    get() = TranslationFlags.model.keyOf(viewerFlags and TranslationFlags.MODEL_MASK)

private fun <T> Map<T, Long>.keyOf(flag: Long): T? = entries.find { it.value == flag }?.key

/** The bits of [Manga.viewerFlags] after the ones for the reading mode and orientation. */
object TranslationFlags {
    const val TRANSLATE_PAGES_MASK = 0x000000C0L
    const val SHOW_STATUS_MASK = 0x00000300L
    const val MODEL_MASK = 0x00000C00L

    val translatePages = mapOf(true to 0x00000040L, false to 0x00000080L)
    val showStatus = mapOf(true to 0x00000100L, false to 0x00000200L)
    val model = mapOf(TranslationModel.Quality to 0x00000400L, TranslationModel.Fast to 0x00000800L)
}

/** Whether the title is marked as English. Sources and tags also say so of series that aren't. */
val Manga.isInEnglish: Boolean
    get() = title.contains(englishMark)

/** Like "[English]" or "(ENG)". */
private val englishMark = Regex("""[\[({【（]\s*eng(?:lish)?\s*[\])}】）]""", RegexOption.IGNORE_CASE)
