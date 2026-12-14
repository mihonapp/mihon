package mihon.feature.comments

import androidx.compose.runtime.Immutable
import eu.kanade.tachiyomi.source.model.Comment
import eu.kanade.tachiyomi.source.model.CommentFeed
import tachiyomi.core.common.preference.TriState

@Immutable
data class CommentsState(
    val sort: CommentSort = CommentSort.TOP,
    val kind: CommentKind = CommentKind.ALL,
    /** Which of reviews and comments the feeds hold. The filter is offered only for both. */
    val kinds: Set<CommentKind> = emptySet(),
    /** The manga's own source and every other that has it; the filter is offered once there are two. */
    val origins: List<CommentOrigin> = emptyList(),
    /** Sources shown alone or hidden, as the library's filters do. Empty shows every source. */
    val originFilter: Map<Long, TriState> = emptyMap(),
    /** Still looking for the manga on the other sources. */
    val searching: Boolean = false,
    val roots: List<Comment> = emptyList(),
    val rows: List<CommentRow> = emptyList(),
    val collapsed: Set<String> = emptySet(),
    val expandedReplies: Set<String> = emptySet(),
    val loadingReplies: Set<String> = emptySet(),
    /** When set, the sheet shows only this comment and its replies. */
    val focus: String? = null,
    /** Nothing has arrived yet. */
    val loading: Boolean = false,
    /** Something has arrived, and the rest is still being fetched. */
    val loadingMore: Boolean = false,
    /** Fetching stopped with pages left, so the sheet offers to load more. */
    val hasMore: Boolean = false,
    val loaded: Boolean = false,
    val reviewCount: Int = 0,
    val commentCount: Int = 0,
    val error: Throwable? = null,
) {
    val isEmpty: Boolean get() = loaded && roots.isEmpty()

    fun shows(origin: Long): Boolean {
        val filter = originFilter[origin]
        if (filter == TriState.ENABLED_NOT) return false
        return filter == TriState.ENABLED_IS || TriState.ENABLED_IS !in originFilter.values
    }
}

/** One source in the sheet's source filter, with how many comments it has brought. */
@Immutable
data class CommentOrigin(
    val id: Long,
    val name: String,
    /** `null` until its thread has come back. */
    val count: Int?,
)

enum class CommentKind {
    ALL,
    REVIEWS,
    COMMENTS,
    ;

    fun admits(feed: CommentFeed, comment: Comment): Boolean = when (this) {
        ALL -> true
        REVIEWS -> isReview(feed, comment)
        COMMENTS -> !isReview(feed, comment)
    }

    val next: CommentKind get() = entries[(ordinal + 1) % entries.size]

    companion object {
        /** A comments feed can carry reviews too, told apart by their rating. */
        fun isReview(feed: CommentFeed, comment: Comment): Boolean =
            feed.type == CommentFeed.Type.Reviews || comment.rating != null
    }
}

/** One feed's thread for one chapter, or for the manga, as fetched so far. */
internal data class CommentThread(
    val comments: List<Comment> = emptyList(),
    val total: Int? = null,
    /** A page has come back, so an empty thread means none rather than not yet. */
    val loaded: Boolean = false,
    /** Nothing more is being fetched: the site ran out, it failed, or the page limit was reached. */
    val done: Boolean = false,
    val hasMore: Boolean = false,
    val nextPage: Int = 1,
    val nextCursor: String? = null,
    val failure: Throwable? = null,
    val loadingReplies: Set<String> = emptySet(),
    val replyPages: Map<String, Int> = emptyMap(),
    val replyCursors: Map<String, String?> = emptyMap(),
) {
    /** What is worth keeping for the next screen: what was fetched, not what was happening. */
    fun settled() = copy(
        loadingReplies = emptySet(),
        done = done && failure == null,
        hasMore = hasMore && failure == null,
        failure = null,
    )
}
