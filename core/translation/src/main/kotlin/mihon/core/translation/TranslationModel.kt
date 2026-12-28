package mihon.core.translation

/**
 * What translates the text of pages.
 */
enum class TranslationModel(
    /** The name its makers gave it. */
    val modelName: String,
    internal val files: List<TranslationFile>,
) {
    /** Knows the rest of the page and what people say in manga. Takes a fast processor and a lot of memory. */
    Quality("PLaMo 3 Translate 0.8B", plamoFiles),

    /** Takes little of either, for translations that are often wrong. */
    Fast("Firefox Translations", mozillaFiles),
    ;

    /** How much there is to download for it when nothing is there yet, in bytes. */
    val downloadSize: Long get() = (readingFiles + files).sumOf { it.size }
}
