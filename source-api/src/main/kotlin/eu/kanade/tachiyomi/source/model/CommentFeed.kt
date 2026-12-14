package eu.kanade.tachiyomi.source.model

/**
 * One discussion a site keeps, such as its comments or its reviews.
 *
 * @property key Unique among the source's feeds, and passed back to the source as is.
 * @property name What the feed is, shown to the user as given.
 * @property targets Whether the feed is kept per chapter, for the whole manga, or both.
 * @property type Whether the feed holds comments or reviews.
 * @property lazyReplies Whether replies come from a separate call with
 * [eu.kanade.tachiyomi.source.CommentSource.getComments]'s `parent`, rather than inside [Comment.replies].
 * @since tachiyomix 1.8
 */
data class CommentFeed(
    val key: String,
    val name: String,
    val targets: Set<Target> = setOf(Target.Chapter),
    val type: Type = Type.Comments,
    val lazyReplies: Boolean = false,
) {

    enum class Target {
        Manga,
        Chapter,
    }

    enum class Type {
        Comments,
        Reviews,
    }
}
