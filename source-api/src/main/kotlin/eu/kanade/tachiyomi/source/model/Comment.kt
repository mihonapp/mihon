package eu.kanade.tachiyomi.source.model

/**
 * A comment or review on the source.
 *
 * Fill in what the site has and leave the rest; the app shows only what is set.
 *
 * Replies may be nested in [replies], or returned in the same flat list with [parentId] set. Don't
 * do both for the same comment.
 *
 * @property id Unique within its feed.
 * @property body The comment as an HTML fragment. Plain text is a valid fragment.
 * @property avatarUrl Absolute URL of the author's picture. Leave it `null` if the site gives everyone
 * the same default one.
 * @property postedAt When it was posted, in epoch milliseconds. `0` if unknown.
 * @property score Net score of the comment, `null` if the site has none.
 * @property likes Number of likes, `null` if unknown. Never derived from [score].
 * @property dislikes Number of dislikes, `null` if unknown. Never derived from [score].
 * @property rating The author's rating of the manga, for a review.
 * @property reactions Reactions shown under the comment, as the site labels them.
 * @property replyCount Number of replies on the site, which may be more than [replies] holds.
 * @property parentId Id of the comment this one replies to, for a source that returns a flat list.
 * @property pinned Whether the site keeps it at the top.
 * @property byUploader Whether it was posted by whoever uploaded or translated the manga on the site.
 * @property deleted Whether it was removed but kept because something replies to it.
 * @property url Absolute URL of the comment on the site.
 * @property chapterName The site's name for the chapter it is on, for a feed that mixes chapters.
 * @since tachiyomix 1.8
 */
data class Comment(
    val id: String,
    val body: String,
    val author: String,
    val avatarUrl: String? = null,
    val postedAt: Long = 0L,
    val score: Int? = null,
    val likes: Int? = null,
    val dislikes: Int? = null,
    val rating: Rating? = null,
    val reactions: List<Reaction> = emptyList(),
    val replyCount: Int = 0,
    val replies: List<Comment> = emptyList(),
    val parentId: String? = null,
    val pinned: Boolean = false,
    val byUploader: Boolean = false,
    val deleted: Boolean = false,
    val url: String? = null,
    val chapterName: String? = null,
) {

    /**
     * Rating given in a review.
     *
     * @property value The rating, between 0 and [maximum].
     * @property maximum The top of the site's scale, such as 5, 10 or 100.
     */
    data class Rating(
        val value: Double,
        val maximum: Double = 5.0,
    )

    /**
     * A reaction to a comment.
     *
     * @property label What the reaction is, shown to the user as given.
     * @property emoji Emoji shown with [label], if the site has one.
     * @property count How many gave it, `null` if unknown.
     * @property sentiment Whether it judges the manga for or against. Set it for a site whose reviews
     * give a verdict instead of a [Rating].
     */
    data class Reaction(
        val label: String,
        val emoji: String? = null,
        val count: Int? = null,
        val sentiment: Sentiment = Sentiment.Neutral,
    )

    enum class Sentiment {
        Positive,
        Neutral,
        Negative,
    }
}
