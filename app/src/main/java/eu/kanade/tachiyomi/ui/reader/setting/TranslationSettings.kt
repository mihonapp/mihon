package eu.kanade.tachiyomi.ui.reader.setting

import eu.kanade.domain.manga.model.isInEnglish
import eu.kanade.domain.manga.model.showTranslationStatus
import eu.kanade.domain.manga.model.translatePages
import eu.kanade.domain.manga.model.translationModel
import mihon.core.translation.TranslationModel
import tachiyomi.domain.manga.model.Manga

/** How pages are translated, for all series or with what applies to one of them. */
data class TranslationSettings(
    val translatePages: Boolean,
    val skipEnglish: Boolean,
    val showStatus: Boolean,
    /** Whether the status is also put in words. */
    val showText: Boolean,
    val model: TranslationModel,
) {
    /** What's picked for [manga] goes first, also when it says it's in English. */
    fun resolvedFor(manga: Manga): TranslationSettings {
        val isSkipped = skipEnglish && manga.isInEnglish
        return copy(
            translatePages = manga.translatePages ?: (translatePages && !isSkipped),
            showStatus = manga.showTranslationStatus ?: showStatus,
            model = manga.translationModel ?: model,
        )
    }
}

/** What the pages in the viewer are translated with, or null when they aren't. */
data class PageTranslation(val model: TranslationModel?)
