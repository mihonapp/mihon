package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga

/**
 * Represents a source that can resolve a URL into a specific type of [Resource].
 */
interface ResolvableSource {

    /**
     * Checks whether the given [url] can be resolved by this source.
     *
     * @param url The URL to test.
     * @return `true` if this source can resolve the URL, `false` otherwise.
     */
    fun isResolvable(url: String): Boolean

    /**
     * Resolves the given [url] into a [Resource].
     *
     * @param url The URL to resolve.
     * @return The resolved [Resource].
     * @throws Exception if the resource cannot be resolved.
     */
    suspend fun resolve(url: String): Resource

    sealed interface Resource {

        /**
         * A manga resource, optionally containing a specific chapter.
         *
         * @property manga The resolved manga metadata.
         * @property chapter An optional specific chapter of the manga.
         */
        class Manga(
            val manga: SManga,
            val chapter: SChapter? = null,
        ) : Resource
    }
}
