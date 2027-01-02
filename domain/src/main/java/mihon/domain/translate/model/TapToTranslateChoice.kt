package mihon.domain.translate.model

/**
 * What was chosen for a single entry.
 *
 * @property isEnabled null when the entry follows [TapToTranslateDefault].
 */
data class TapToTranslateChoice(
    val isEnabled: Boolean? = null,
    val englishMangaId: Long? = null,
)
