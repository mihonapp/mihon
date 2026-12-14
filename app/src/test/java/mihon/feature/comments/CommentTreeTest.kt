package mihon.feature.comments

import eu.kanade.tachiyomi.source.model.Comment
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CommentTreeTest {

    private fun comment(
        id: String,
        parentId: String? = null,
        score: Int? = null,
        postedAt: Long = 0L,
        pinned: Boolean = false,
        replies: List<Comment> = emptyList(),
        replyCount: Int = replies.size,
    ) = Comment(
        id = id,
        body = id,
        author = "author-$id",
        parentId = parentId,
        score = score,
        postedAt = postedAt,
        pinned = pinned,
        replies = replies,
        replyCount = replyCount,
    )

    @Test
    fun `nests a flat list by its parent ids`() {
        val flat = listOf(
            comment("1"),
            comment("2", parentId = "1"),
            comment("3", parentId = "2"),
            comment("4"),
        )

        val roots = CommentTree.build(flat)

        roots.map { it.id } shouldBe listOf("1", "4")
        roots[0].replies.map { it.id } shouldBe listOf("2")
        roots[0].replies[0].replies.map { it.id } shouldBe listOf("3")
    }

    @Test
    fun `leaves an already nested list alone`() {
        val nested = listOf(comment("1", replies = listOf(comment("2", parentId = "1"))))

        CommentTree.build(nested) shouldBe nested
    }

    @Test
    fun `treats a reply with no parent in the page as a root`() {
        val flat = listOf(comment("2", parentId = "missing"), comment("3"))

        CommentTree.build(flat).map { it.id } shouldBe listOf("2", "3")
    }

    @Test
    fun `drops a repeated id rather than drawing it twice`() {
        val flat = listOf(comment("1"), comment("1"), comment("2", parentId = "1"))

        val roots = CommentTree.build(flat)

        roots.size shouldBe 1
        roots[0].replies.map { it.id } shouldBe listOf("2")
    }

    @Test
    fun `survives a comment that is its own parent`() {
        val flat = listOf(comment("1", parentId = "1"))

        CommentTree.build(flat).map { it.id } shouldBe listOf("1")
    }

    @Test
    fun `survives a parent cycle between two comments`() {
        val flat = listOf(comment("1", parentId = "2"), comment("2", parentId = "1"))

        // Whichever way it is broken, both comments survive and nothing loops.
        CommentTree.count(CommentTree.build(flat)) shouldBe 2
    }

    @Test
    fun `keeps a flat reply whose parent already carries nested ones`() {
        val mixed = listOf(
            comment("1", replies = listOf(comment("1a", parentId = "1"))),
            comment("1b", parentId = "1"),
        )

        val roots = CommentTree.build(mixed)

        roots.map { it.id } shouldBe listOf("1")
        roots[0].replies.map { it.id } shouldBe listOf("1a", "1b")
    }

    @Test
    fun `does not double a reply that arrived nested and flat`() {
        val mixed = listOf(
            comment("1", replies = listOf(comment("1a", parentId = "1"))),
            comment("1a", parentId = "1"),
        )

        val roots = CommentTree.build(mixed)

        roots[0].replies.map { it.id } shouldBe listOf("1a")
        CommentTree.count(roots) shouldBe 2
    }

    @Test
    fun `drops a repeated id nested inside a reply chain`() {
        val nested = listOf(
            comment("1", replies = listOf(comment("dupe"))),
            comment("2", replies = listOf(comment("dupe"))),
        )

        val roots = CommentTree.build(nested)

        CommentTree.flatten(roots).map { it.key } shouldBe listOf("body:1", "body:dupe", "hide:1", "body:2")
    }

    @Test
    fun `orders siblings at every level by likes`() {
        val roots = listOf(
            comment("low", score = 1, replies = listOf(comment("a", score = 1), comment("b", score = 9))),
            comment("high", score = 5),
        )

        val sorted = CommentTree.sortedBy(roots, compareByDescending { it.score ?: 0 })

        sorted.map { it.id } shouldBe listOf("high", "low")
        sorted[1].replies.map { it.id } shouldBe listOf("b", "a")
    }

    @Test
    fun `leaves ties in the order they arrived`() {
        val roots = listOf(comment("1"), comment("2"), comment("3"))

        CommentTree.sortedBy(roots, compareBy { 0 }).map { it.id } shouldBe listOf("1", "2", "3")
    }

    @Test
    fun `a site id cannot collide with a reply control key`() {
        val roots = listOf(comment("1", replies = listOf(comment("reply"))), comment("hide:1"))

        val keys = CommentTree.flatten(roots, expandedReplies = setOf("1")).map { it.key }

        keys shouldBe listOf("body:1", "body:reply", "hide:1", "body:hide:1")
        keys.distinct() shouldBe keys
    }

    @Test
    fun `reply expansion keeps the parent visible and opens each nesting level independently`() {
        val roots = listOf(comment("1", replies = listOf(comment("1a", replies = listOf(comment("1b"))))))

        CommentTree.flatten(roots, expandedReplies = emptySet()).map { it.key } shouldBe listOf("body:1")
        CommentTree.flatten(roots, expandedReplies = setOf("1")).map { it.key } shouldBe
            listOf("body:1", "body:1a", "hide:1")
        CommentTree.flatten(roots, expandedReplies = setOf("1", "1a")).map { it.key } shouldBe
            listOf("body:1", "body:1a", "body:1b", "hide:1a", "hide:1")
    }

    @Test
    fun `closes an open comment after its replies and the ones still to come`() {
        val roots = listOf(comment("1", replies = listOf(comment("1a")), replyCount = 5), comment("2"))

        val rows = CommentTree.flatten(roots, lazyReplies = true, expandedReplies = setOf("1"))

        rows.map { it.key } shouldBe listOf("body:1", "body:1a", "more:1", "hide:1", "body:2")
        rows[1].ancestors shouldBe listOf("1")
        rows[3].ancestors shouldBe emptyList()
    }

    @Test
    fun `closed replies do not offer an extra paging row`() {
        val roots = listOf(comment("1", replyCount = 12))

        CommentTree.flatten(roots, lazyReplies = true, expandedReplies = emptySet())
            .map { it.key } shouldBe listOf("body:1")
        CommentTree.flatten(roots, lazyReplies = true, expandedReplies = setOf("1"))
            .filterIsInstance<CommentRow.MoreReplies>().single().count shouldBe 12
    }

    @Test
    fun `walks the forest depth first, carrying the ancestors`() {
        val roots = listOf(
            comment("1", replies = listOf(comment("1a"), comment("1b"))),
            comment("2"),
        )

        val rows = CommentTree.flatten(roots)

        rows.map { it.key } shouldBe listOf("body:1", "body:1a", "body:1b", "hide:1", "body:2")
        rows[1].ancestors shouldBe listOf("1")
    }

    @Test
    fun `hides a collapsed subtree and says how much it hid`() {
        val roots = listOf(
            comment("1", replies = listOf(comment("1a", replies = listOf(comment("1a1"))))),
        )

        val rows = CommentTree.flatten(roots, collapsed = setOf("1"))

        rows.map { it.key } shouldBe listOf("body:1")
        (rows[0] as CommentRow.Body).hiddenCount shouldBe 2
    }

    @Test
    fun `offers to continue a thread rather than indenting past the cap`() {
        // One root plus enough replies to run past DISPLAY_DEPTH.
        var deepest = comment("d${CommentTree.DISPLAY_DEPTH}")
        for (level in CommentTree.DISPLAY_DEPTH - 1 downTo 0) {
            deepest = comment("d$level", replies = listOf(deepest))
        }

        val rows = CommentTree.flatten(listOf(deepest))

        rows.count { it is CommentRow.ContinueThread } shouldBe 1
        rows.filterIsInstance<CommentRow.Body>().size shouldBe CommentTree.DISPLAY_DEPTH
    }

    @Test
    fun `shows the rest of a thread once it is focused`() {
        var deepest = comment("d${CommentTree.DISPLAY_DEPTH}")
        for (level in CommentTree.DISPLAY_DEPTH - 1 downTo 0) {
            deepest = comment("d$level", replies = listOf(deepest))
        }

        val rows = CommentTree.flatten(listOf(deepest), focus = "d1")

        rows.first().key shouldBe "body:d1"
        rows.none { it is CommentRow.ContinueThread } shouldBe true
    }

    @Test
    fun `offers the replies a lazy site has not sent`() {
        val roots = listOf(comment("1", replies = listOf(comment("1a")), replyCount = 12))

        val rows = CommentTree.flatten(roots, lazyReplies = true)

        val more = rows.filterIsInstance<CommentRow.MoreReplies>().single()
        more.count shouldBe 11
    }

    @Test
    fun `does not offer replies on a site that sends them all`() {
        val roots = listOf(comment("1", replies = listOf(comment("1a")), replyCount = 12))

        CommentTree.flatten(roots, lazyReplies = false)
            .none { it is CommentRow.MoreReplies } shouldBe true
    }

    @Test
    fun `flattens a thread far deeper than anything a screen could show`() {
        var deepest = comment("d10000")
        repeat(10_000) { level -> deepest = comment("d$level", replies = listOf(deepest)) }

        CommentTree.flatten(listOf(deepest)).isNotEmpty() shouldBe true
    }

    @Test
    fun `merges lazily fetched replies without repeating the ones already there`() {
        val roots = listOf(comment("1", replies = listOf(comment("1a")), replyCount = 3))

        val updated = CommentTree.addReplies(roots, "1", listOf(comment("1a"), comment("1b")), complete = false)

        updated[0].replies.map { it.id } shouldBe listOf("1a", "1b")
    }

    @Test
    fun `settles the reply count once the site says there is no more`() {
        val roots = listOf(comment("1", replies = listOf(comment("1a")), replyCount = 9))

        val updated = CommentTree.addReplies(roots, "1", listOf(comment("1b")), complete = true)

        updated[0].replies.map { it.id } shouldBe listOf("1a", "1b")
        updated[0].replyCount shouldBe 2
    }

    @Test
    fun `counts every comment in the forest`() {
        val roots = listOf(
            comment("1", replies = listOf(comment("1a"), comment("1b", replies = listOf(comment("1b1"))))),
            comment("2"),
        )

        CommentTree.count(roots) shouldBe 5
    }

    @Test
    fun `knows every id in the forest, replies included`() {
        val roots = listOf(comment("1", replies = listOf(comment("1a"))), comment("2"))

        CommentTree.ids(roots) shouldBe setOf("1", "1a", "2")
    }
}
