package mihon.feature.comments

import eu.kanade.tachiyomi.source.model.Comment

/**
 * Turns what a source returned into the rows the sheet draws.
 *
 * Sources are code the app didn't compile, so this breaks `parentId` cycles, drops repeated ids and
 * keeps a reply whose parent is missing as a top-level comment.
 */
object CommentTree {

    /** How deep the sheet indents before it offers to continue the thread on its own. */
    const val DISPLAY_DEPTH = 5

    /** Nests a flat list by [Comment.parentId], or passes an already nested one through. */
    fun build(comments: List<Comment>): List<Comment> {
        val unique = comments.distinctBy { it.id }
        val byId = unique.associateBy { it.id }
        fun hasParent(comment: Comment) = comment.parentId != null &&
            comment.parentId != comment.id &&
            byId.containsKey(comment.parentId)

        if (unique.none(::hasParent)) return dedupe(unique)

        val children = unique.filter(::hasParent).groupBy { it.parentId!! }
        val attached = mutableSetOf<String>()

        fun attach(comment: Comment, seen: Set<String>): Comment {
            attached += comment.id
            val nested = children[comment.id].orEmpty()
                .filterNot { it.id in seen }
                .map { attach(it, seen + it.id) }
            // A reply the source sent both nested and flat is kept once.
            val known = comment.replies.mapTo(mutableSetOf()) { it.id }
            val added = nested.filterNot { it.id in known }
            if (added.isEmpty()) return comment
            return comment.copy(
                replies = comment.replies + added,
                replyCount = maxOf(comment.replyCount, comment.replies.size + added.size),
            )
        }

        val forest = unique
            .filterNot(::hasParent)
            .map { attach(it, setOf(it.id)) }
            .toMutableList()
        // Members of a closed cycle have no root among them, so the first one seen becomes it.
        unique.forEach { comment ->
            if (comment.id !in attached) forest += attach(comment, setOf(comment.id))
        }
        return dedupe(forest)
    }

    /** Siblings at every level in [comparator]'s order, keeping ties as they arrived. */
    fun sortedBy(roots: List<Comment>, comparator: Comparator<Comment>): List<Comment> {
        fun order(level: List<Comment>): List<Comment> = level
            .sortedWith(comparator)
            .map { if (it.replies.isEmpty()) it else it.copy(replies = order(it.replies)) }
        return order(roots)
    }

    /**
     * The forest as a flat list of rows. Iterative, since a thread can be as deep as the site allows.
     *
     * @param lazyReplies whether replies the site has but didn't send can be asked for.
     * @param focus when set, only this comment and its replies.
     */
    fun flatten(
        roots: List<Comment>,
        collapsed: Set<String> = emptySet(),
        expandedReplies: Set<String> = ids(roots),
        loadingReplies: Set<String> = emptySet(),
        lazyReplies: Boolean = false,
        focus: String? = null,
    ): List<CommentRow> {
        val start = if (focus == null) roots else listOfNotNull(find(roots, focus))
        val rows = mutableListOf<CommentRow>()

        // A row already built waits on the stack until the replies that come before it are added.
        data class Pending(val comment: Comment, val ancestors: List<String>, val row: CommentRow? = null)

        val stack = ArrayDeque<Pending>()
        start.asReversed().forEach { stack.addLast(Pending(it, emptyList())) }

        while (stack.isNotEmpty()) {
            val (comment, ancestors, built) = stack.removeLast()
            if (built != null) {
                rows += built
                continue
            }
            val folded = comment.id in collapsed
            rows += CommentRow.Body(
                comment = comment,
                ancestors = ancestors,
                collapsed = folded,
                hiddenCount = if (folded) countReplies(comment) else 0,
            )
            if (folded || comment.id !in expandedReplies) continue

            val missing = comment.replyCount - comment.replies.size
            val hasMore = lazyReplies && missing > 0
            if (comment.replies.isEmpty() && !hasMore) continue

            val loadingFirst = comment.replies.isEmpty() && comment.id in loadingReplies
            stack.addLast(Pending(comment, ancestors, CommentRow.HideReplies(comment, ancestors, loadingFirst)))

            // The cap counts from the focused comment, so focusing lets the reader keep going.
            if (ancestors.size + 1 >= DISPLAY_DEPTH && comment.replies.isNotEmpty()) {
                rows += CommentRow.ContinueThread(comment, ancestors + comment.id, countReplies(comment))
                continue
            }

            if (hasMore && !loadingFirst) {
                val more = CommentRow.MoreReplies(
                    comment = comment,
                    ancestors = ancestors + comment.id,
                    count = missing,
                    loading = comment.id in loadingReplies,
                )
                stack.addLast(Pending(comment, ancestors, more))
            }
            comment.replies.asReversed().forEach { stack.addLast(Pending(it, ancestors + comment.id)) }
        }
        return rows
    }

    fun find(roots: List<Comment>, id: String): Comment? {
        val stack = ArrayDeque(roots)
        while (stack.isNotEmpty()) {
            val comment = stack.removeLast()
            if (comment.id == id) return comment
            stack.addAll(comment.replies)
        }
        return null
    }

    fun ids(roots: List<Comment>): Set<String> {
        val ids = mutableSetOf<String>()
        val stack = ArrayDeque(roots)
        while (stack.isNotEmpty()) {
            val comment = stack.removeLast()
            ids += comment.id
            stack.addAll(comment.replies)
        }
        return ids
    }

    fun count(roots: List<Comment>): Int = roots.sumOf { 1 + countReplies(it) }

    /**
     * Appends a page of replies to the comment that asked for them.
     *
     * @param complete settles [Comment.replyCount] at what arrived, so a count that includes replies
     * the site won't serve doesn't leave a row asking for them forever.
     */
    fun addReplies(
        roots: List<Comment>,
        parentId: String,
        replies: List<Comment>,
        complete: Boolean,
    ): List<Comment> = roots.map {
        when {
            it.id == parentId -> {
                val known = it.replies.mapTo(mutableSetOf()) { reply -> reply.id }
                val merged = it.replies + replies.filterNot { reply -> reply.id in known }
                it.copy(
                    replies = merged,
                    replyCount = if (complete) merged.size else maxOf(it.replyCount, merged.size),
                )
            }
            it.replies.isEmpty() -> it
            else -> it.copy(replies = addReplies(it.replies, parentId, replies, complete))
        }
    }

    private fun countReplies(comment: Comment): Int {
        var total = 0
        val stack = ArrayDeque(comment.replies)
        while (stack.isNotEmpty()) {
            total++
            stack.addAll(stack.removeLast().replies)
        }
        return total
    }

    /** Removes every repeated id, with the repeat's replies, wherever in the forest it is. */
    private fun dedupe(roots: List<Comment>): List<Comment> {
        if (count(roots) == ids(roots).size) return roots
        val seen = mutableSetOf<String>()
        fun prune(level: List<Comment>): List<Comment> = level.mapNotNull { comment ->
            when {
                !seen.add(comment.id) -> null
                comment.replies.isEmpty() -> comment
                else -> comment.copy(replies = prune(comment.replies))
            }
        }
        return prune(roots)
    }
}

/** One row of the comments sheet. [ancestors] runs from the root down to the row's parent. */
sealed interface CommentRow {

    val ancestors: List<String>

    /** Stable across reloads, so the list keeps its scroll position. */
    val key: String

    data class Body(
        val comment: Comment,
        override val ancestors: List<String>,
        val collapsed: Boolean,
        val hiddenCount: Int,
    ) : CommentRow {
        override val key: String get() = "body:${comment.id}"
    }

    /** Replies the site has but hasn't sent yet. */
    data class MoreReplies(
        val comment: Comment,
        override val ancestors: List<String>,
        val count: Int,
        val loading: Boolean,
    ) : CommentRow {
        override val key: String get() = "more:${comment.id}"
    }

    /** The end of an open comment's replies, drawn at the comment's own depth. */
    data class HideReplies(
        val comment: Comment,
        override val ancestors: List<String>,
        val loading: Boolean,
    ) : CommentRow {
        override val key: String get() = "hide:${comment.id}"
    }

    /** Replies too deep to indent further, opened as a thread of their own. */
    data class ContinueThread(
        val comment: Comment,
        override val ancestors: List<String>,
        val count: Int,
    ) : CommentRow {
        override val key: String get() = "deep:${comment.id}"
    }
}
