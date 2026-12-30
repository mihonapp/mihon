package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.ReadingProgress
import eu.kanade.tachiyomi.source.model.SManga

/**
 * A source that keeps the user's reading progress, such as a self-hosted server.
 *
 * The app only passes manga of this source, and only once the user turned on syncing for its extension.
 *
 * @since tachiyomix 1.7
 */
interface ProgressSource : Source {

    /**
     * Returns the user's progress in the [manga].
     *
     * @throws Exception if the progress can't be retrieved.
     */
    suspend fun getReadingProgress(manga: SManga): ReadingProgress

    /**
     * Marks the chapters of the [manga] up to and including [lastChapterRead] as read.
     *
     * This can be called again with progress the source already has.
     *
     * @param lastChapterRead The number of the chapter.
     * @throws Exception if the progress can't be saved.
     */
    suspend fun setReadingProgress(manga: SManga, lastChapterRead: Double)
}
