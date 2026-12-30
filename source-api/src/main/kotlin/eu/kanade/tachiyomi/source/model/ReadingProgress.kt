package eu.kanade.tachiyomi.source.model

/**
 * The user's progress in a manga, as kept by its source.
 *
 * @property lastChapterRead Number of the last chapter read without unread chapters before it, or `0` if there is none.
 * @property totalChapters Number of the last available chapter, or `0` if unknown. The manga counts as completed once
 * [lastChapterRead] reaches it.
 * @since tachiyomix 1.7
 */
class ReadingProgress(
    val lastChapterRead: Double,
    val totalChapters: Long,
)
