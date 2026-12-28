package mihon.core.translation

/**
 * Translates texts to English.
 */
internal interface TextTranslator {

    /**
     * Translates the ones of [texts], which are all on the page in reading order, that are at [indices], and passes each
     * translation on with its index. Some are done before earlier ones.
     */
    suspend fun translate(
        texts: List<String>,
        language: Language,
        indices: Collection<Int>,
        onTranslated: suspend (index: Int, translation: String) -> Unit,
    )

    /** Frees the memory it takes. */
    suspend fun close()
}
