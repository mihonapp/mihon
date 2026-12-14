package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.Comment
import eu.kanade.tachiyomi.source.model.CommentFeed
import eu.kanade.tachiyomi.source.model.CommentsPage
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga

/**
 * A source that can serve the comments and reviews its site keeps about a manga and its chapters.
 *
 * Comments are read-only: the app shows them, and opens [Comment.url] for anything else.
 *
 * @since tachiyomix 1.8
 */
interface CommentSource : Source {

    /**
     * Discussions the site keeps, such as its comments and its reviews, in the order to show them.
     */
    val commentFeeds: List<CommentFeed>

    /**
     * Get a page of comments.
     *
     * Throwing shows the error to the user, while an empty page means there are no comments.
     *
     * @param manga the manga the comments are about.
     * @param chapter the chapter the comments are on, or `null` for the manga's own discussion.
     * @param feed one of [commentFeeds] whose [CommentFeed.targets] include what is asked for.
     * @param page the page number to retrieve, starting at 1.
     * @param cursor [CommentsPage.nextCursor] of the previous page, `null` for the first one.
     * @param parent the comment whose replies to retrieve, or `null` for the top level. Only set for
     * a feed with [CommentFeed.lazyReplies].
     */
    suspend fun getComments(
        manga: SManga,
        chapter: SChapter?,
        feed: CommentFeed,
        page: Int,
        cursor: String?,
        parent: Comment?,
    ): CommentsPage
}
