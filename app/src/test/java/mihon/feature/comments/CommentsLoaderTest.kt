package mihon.feature.comments

import eu.kanade.tachiyomi.source.CommentSource
import eu.kanade.tachiyomi.source.model.Comment
import eu.kanade.tachiyomi.source.model.CommentFeed
import eu.kanade.tachiyomi.source.model.CommentsPage
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

class CommentsLoaderTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterEach
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `fetches every page and shows them as one thread`() = runBlocking<Unit> {
        val source = FakeSource(listOf(COMMENTS)) { _, _, page, _ ->
            CommentsPage(listOf(comment("p$page")), hasNextPage = page < 3)
        }
        val loader = loader(source, CommentFeed.Target.Manga)

        loader.open()
        waitFor("every page") { loader.state.value.let { it.loaded && !it.loadingMore } }

        loader.state.value.roots.map { it.id } shouldBe listOf("0/p1", "0/p2", "0/p3")
        loader.state.value.commentCount shouldBe 3
        loader.state.value.hasMore shouldBe false
    }

    @Test
    fun `a page that repeats what arrived ends the thread`() = runBlocking<Unit> {
        val source = FakeSource(listOf(COMMENTS)) { _, _, _, _ ->
            CommentsPage(listOf(comment("same")), hasNextPage = true)
        }
        val loader = loader(source, CommentFeed.Target.Manga)

        loader.open()
        waitFor("the end") { loader.state.value.let { it.loaded && !it.loadingMore } }

        source.requests.size shouldBe 2
        loader.state.value.roots.size shouldBe 1
    }

    @Test
    fun `keeps reviews and comments apart, even with the same ids`() = runBlocking<Unit> {
        val source = FakeSource(listOf(COMMENTS, REVIEWS)) { _, _, _, _ ->
            CommentsPage(listOf(comment("1")), hasNextPage = false)
        }
        val loader = loader(source, CommentFeed.Target.Manga)

        loader.open()
        waitFor("both feeds") { loader.state.value.let { it.loaded && !it.loadingMore } }

        loader.state.value.roots.map { it.id } shouldBe listOf("0/1", "1/1")
        loader.state.value.kinds shouldBe setOf(CommentKind.COMMENTS, CommentKind.REVIEWS)
        loader.state.value.reviewCount shouldBe 1
        loader.state.value.commentCount shouldBe 1

        loader.setKind(CommentKind.REVIEWS)
        loader.state.value.roots.map { it.id } shouldBe listOf("1/1")
    }

    @Test
    fun `counts a rated comment as a review`() = runBlocking<Unit> {
        val source = FakeSource(listOf(COMMENTS)) { _, _, _, _ ->
            CommentsPage(
                listOf(comment("plain"), comment("rated").copy(rating = Comment.Rating(4.0))),
                hasNextPage = false,
            )
        }
        val loader = loader(source, CommentFeed.Target.Manga)

        loader.open()
        waitFor("comments") { loader.state.value.loaded }

        loader.state.value.kinds shouldBe setOf(CommentKind.COMMENTS, CommentKind.REVIEWS)
        loader.setKind(CommentKind.COMMENTS)
        loader.state.value.roots.map { it.id } shouldBe listOf("0/plain")
    }

    @Test
    fun `asks the right feed for replies, with its own id`() = runBlocking<Unit> {
        val lazy = COMMENTS.copy(lazyReplies = true)
        val source = FakeSource(listOf(lazy)) { _, _, _, parent ->
            if (parent == null) {
                CommentsPage(listOf(comment("parent").copy(replyCount = 1)), hasNextPage = false)
            } else {
                CommentsPage(listOf(comment("reply")), hasNextPage = false)
            }
        }
        val loader = loader(source, CommentFeed.Target.Manga)

        loader.open()
        waitFor("parent") { loader.state.value.loaded }
        loader.toggleReplies(loader.state.value.roots.single())
        waitFor("reply") { loader.state.value.roots.single().replies.isNotEmpty() }

        source.requests.last().parent?.id shouldBe "parent"
        loader.state.value.rows.map { it.key } shouldBe listOf("body:0/parent", "body:0/reply", "hide:0/parent")
    }

    @Test
    fun `shows a failure, and fetches again on reload`() = runBlocking<Unit> {
        var fail = true
        val source = FakeSource(listOf(COMMENTS)) { _, _, _, _ ->
            if (fail) error("site is down")
            CommentsPage(listOf(comment("1")), hasNextPage = false)
        }
        val loader = loader(source, CommentFeed.Target.Manga)

        loader.open()
        waitFor("failure") { loader.state.value.error != null }
        loader.state.value.error?.message shouldBe "site is down"

        fail = false
        loader.reload()
        waitFor("comments") { loader.state.value.roots.isNotEmpty() }
        loader.state.value.error shouldBe null
    }

    @Test
    fun `preloads a chapter without showing it, and shows it without asking again`() = runBlocking<Unit> {
        val source = FakeSource(listOf(CHAPTER_COMMENTS)) { _, chapter, _, _ ->
            CommentsPage(listOf(comment(chapter!!.url)), hasNextPage = false)
        }
        val loader = loader(source, CommentFeed.Target.Chapter)

        loader.setChapter(chapter("/1"), load = true)
        loader.preload(chapter("/2"))
        waitFor("both chapters") { source.requests.size == 2 }
        loader.state.value.roots.map { it.id } shouldBe listOf("0//1")

        loader.setChapter(chapter("/2"), load = true)
        waitFor("next chapter") { loader.state.value.roots.map { it.id } == listOf("0//2") }
        source.requests.size shouldBe 2
    }

    @Test
    fun `reopening a title shows what it fetched before without asking again`() = runBlocking<Unit> {
        val source = FakeSource(listOf(COMMENTS)) { _, _, _, _ ->
            CommentsPage(listOf(comment("1")), hasNextPage = false)
        }
        val manga = manga()
        val first = loader(source, CommentFeed.Target.Manga, manga)
        first.open()
        waitFor("comments") { first.state.value.loaded }

        val second = loader(source, CommentFeed.Target.Manga, manga)
        second.open()
        waitFor("cached comments") { second.state.value.loaded }

        second.state.value.roots.map { it.id } shouldBe listOf("0/1")
        source.requests.size shouldBe 1
    }

    @Test
    fun `does not fetch a chapter it may not load ahead`() = runBlocking<Unit> {
        val source =
            FakeSource(listOf(CHAPTER_COMMENTS)) { _, _, _, _ -> CommentsPage(emptyList(), hasNextPage = false) }
        val loader = loader(source, CommentFeed.Target.Chapter)

        loader.setChapter(chapter("/1"), load = false)
        delay(200)
        source.requests.size shouldBe 0

        loader.open()
        waitFor("opened") { loader.state.value.isEmpty }
        source.requests.size shouldBe 1
    }

    @Test
    fun `offers only the feeds that serve the target`() {
        val source = FakeSource(listOf(COMMENTS)) { _, _, _, _ -> CommentsPage(emptyList(), hasNextPage = false) }

        loader(source, CommentFeed.Target.Manga).isSupported shouldBe true
        loader(source, CommentFeed.Target.Chapter).isSupported shouldBe false
    }

    private fun loader(source: FakeSource, target: CommentFeed.Target, manga: SManga = manga()) = CommentsLoader(
        scope = scope,
        source = source,
        manga = manga,
        target = target,
        preferences = ReaderPreferences(InMemoryPreferenceStore()),
    )

    // Unique, so the process-wide cache doesn't carry one test's threads into another.
    private fun manga() = SManga.create().also { it.url = "/${UUID.randomUUID()}" }

    private fun comment(id: String) = Comment(id = id, body = id, author = "author")

    private fun chapter(url: String) = SChapter.create().also { it.url = url }

    private suspend fun waitFor(what: String, condition: () -> Boolean) {
        val met = withTimeoutOrNull(5_000) {
            while (!condition()) delay(10)
            true
        }
        if (met != true) throw AssertionError("Timed out waiting for $what")
    }

    private class Request(val feed: String, val chapter: SChapter?, val page: Int, val parent: Comment?)

    private class FakeSource(
        override val commentFeeds: List<CommentFeed>,
        private val respond: suspend (CommentFeed, SChapter?, Int, Comment?) -> CommentsPage,
    ) : CommentSource {
        val requests = CopyOnWriteArrayList<Request>()

        override val id = 1L
        override val name = "Fake"
        override val supportsLatest = false

        override suspend fun getComments(
            manga: SManga,
            chapter: SChapter?,
            feed: CommentFeed,
            page: Int,
            cursor: String?,
            parent: Comment?,
        ): CommentsPage {
            requests += Request(feed.key, chapter, page, parent)
            return respond(feed, chapter, page, parent)
        }

        override suspend fun getPopularManga(page: Int): MangasPage = throw UnsupportedOperationException()
        override suspend fun getLatestUpdates(page: Int): MangasPage = throw UnsupportedOperationException()
        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
            throw UnsupportedOperationException()
        override suspend fun getMangaUpdate(
            manga: SManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ): SMangaUpdate = throw UnsupportedOperationException()
        override suspend fun getPageList(chapter: SChapter) = throw UnsupportedOperationException()
    }

    companion object {
        private val COMMENTS = CommentFeed(
            key = "comments",
            name = "Comments",
            targets = setOf(CommentFeed.Target.Manga),
        )
        private val CHAPTER_COMMENTS = COMMENTS.copy(targets = setOf(CommentFeed.Target.Chapter))
        private val REVIEWS = CommentFeed(
            key = "reviews",
            name = "Reviews",
            targets = setOf(CommentFeed.Target.Manga),
            type = CommentFeed.Type.Reviews,
        )
    }
}
