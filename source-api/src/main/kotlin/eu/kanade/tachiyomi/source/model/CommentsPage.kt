package eu.kanade.tachiyomi.source.model

/**
 * A page of comments.
 *
 * @property hasNextPage Whether there is another page to ask for.
 * @property nextCursor Handed back as is when asking for the next page, for a site that pages by cursor.
 * @property total Number of comments in the whole feed, `null` if the site doesn't say.
 * @since tachiyomix 1.8
 */
class CommentsPage(
    val comments: List<Comment>,
    val hasNextPage: Boolean,
    val nextCursor: String? = null,
    val total: Int? = null,
)
