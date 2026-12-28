package mihon.core.translation

import kotlin.time.Duration

/** How far the translation of a page is. */
sealed interface TranslationProgress {
    val isDone: Boolean get() = this is Finished || this is NoText || this is Failed

    data object Waiting : TranslationProgress
    data object LoadingModels : TranslationProgress
    data object FindingText : TranslationProgress
    data class ReadingText(val readCount: Int, val totalCount: Int) : TranslationProgress
    data class Translating(val translatedCount: Int, val totalCount: Int) : TranslationProgress
    data class Finished(
        val language: Language,
        val textCount: Int,
        val findingDuration: Duration,
        val readingDuration: Duration,
        val firstTranslationDuration: Duration,
        val translationDuration: Duration,
    ) : TranslationProgress
    data object NoText : TranslationProgress
    data class Failed(val reason: String) : TranslationProgress
}
