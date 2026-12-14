package mihon.feature.comments

import eu.kanade.tachiyomi.source.CommentSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Comment
import eu.kanade.tachiyomi.source.model.CommentFeed
import eu.kanade.tachiyomi.source.model.CommentsPage
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.TriState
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

        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/p1", "1:0/p2", "1:0/p3")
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

        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/1", "1:1/1")
        loader.state.value.kinds shouldBe setOf(CommentKind.COMMENTS, CommentKind.REVIEWS)
        loader.state.value.reviewCount shouldBe 1
        loader.state.value.commentCount shouldBe 1

        loader.setKind(CommentKind.REVIEWS)
        loader.state.value.roots.map { it.id } shouldBe listOf("1:1/1")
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
        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/plain")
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
        loader.state.value.rows.map { it.key } shouldBe listOf("body:1:0/parent", "body:1:0/reply", "hide:1:0/parent")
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
        loader.state.value.roots.map { it.id } shouldBe listOf("1:0//1")

        loader.setChapter(chapter("/2"), load = true)
        waitFor("next chapter") { loader.state.value.roots.map { it.id } == listOf("1:0//2") }
        source.requests.size shouldBe 2
    }

    @Test
    fun `keeps a chapter's preview after moving on, and shows it again without asking`() = runBlocking<Unit> {
        val source = FakeSource(listOf(CHAPTER_COMMENTS)) { _, chapter, _, _ ->
            CommentsPage(listOf(comment(chapter!!.url)), hasNextPage = false)
        }
        val loader = loader(source, CommentFeed.Target.Chapter)

        loader.setChapter(chapter("/1"), load = true)
        waitFor("the first chapter") { loader.state.value.loaded }
        loader.setChapter(chapter("/2"), load = true)
        waitFor("the second chapter") { loader.state.value.roots.map { it.id } == listOf("1:0//2") }

        loader.preview("/1").first()?.roots?.map { it.id } shouldBe listOf("1:0//1")

        loader.setChapter(chapter("/1"), load = true)
        loader.state.value.roots.map { it.id } shouldBe listOf("1:0//1")
        source.requests.size shouldBe 2
    }

    @Test
    fun `lets go of chapters too far back`() = runBlocking<Unit> {
        val source = FakeSource(listOf(CHAPTER_COMMENTS)) { _, chapter, _, _ ->
            CommentsPage(listOf(comment(chapter!!.url)), hasNextPage = false)
        }
        val loader = loader(source, CommentFeed.Target.Chapter)

        listOf("/1", "/2", "/3", "/4").forEach { url ->
            loader.setChapter(chapter(url), load = true)
            waitFor(url) { loader.state.value.roots.map { it.id } == listOf("1:0/$url") }
        }

        loader.preview("/1").first() shouldBe null
        loader.preview("/2").first()?.loaded shouldBe true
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

        second.state.value.roots.map { it.id } shouldBe listOf("1:0/1")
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
    fun `is there only when some source has comments on the target`() = runBlocking<Unit> {
        val source = FakeSource(listOf(COMMENTS)) { _, _, _, _ -> CommentsPage(emptyList(), hasNextPage = false) }
        val other = FakeSource(listOf(COMMENTS), id = 2) { _, _, _, _ -> CommentsPage(emptyList(), false) }
        val nowhere = CommentMatcher(sources = { emptyList() }, search = { _, _ -> null })

        create(source, CommentFeed.Target.Manga, nowhere) shouldNotBe null
        create(source, CommentFeed.Target.Chapter, nowhere) shouldBe null
        create(PlainSource(), CommentFeed.Target.Manga, nowhere) shouldBe null
        create(PlainSource(), CommentFeed.Target.Manga, matcherFinding(other)) shouldNotBe null
        create(PlainSource(), CommentFeed.Target.Chapter, matcherFinding(other)) shouldBe null
    }

    @Test
    fun `reads the same manga's comments on another source, naming the source on each`() = runBlocking<Unit> {
        val own = FakeSource(listOf(COMMENTS)) { _, _, _, _ -> CommentsPage(listOf(comment("a")), false) }
        val other = FakeSource(listOf(COMMENTS), id = 2, name = "Other") { _, _, _, _ ->
            CommentsPage(listOf(comment("a")), false)
        }
        val loader = loader(own, CommentFeed.Target.Manga, matcher = matcherFinding(other))

        loader.open()
        waitFor("both sources") { loader.state.value.let { it.roots.size == 2 && !it.loadingMore } }

        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/a", "2:0/a")
        loader.state.value.roots.map { loader.sourceName(it) } shouldBe listOf("Fake", "Other")
        loader.state.value.origins.map { it.name to it.count } shouldBe listOf("Fake" to 1, "Other" to 1)
        other.requests.single().manga.title shouldBe TITLE
    }

    @Test
    fun `leaves out a manga whose title only looks like it`() = runBlocking<Unit> {
        val own = FakeSource(listOf(COMMENTS)) { _, _, _, _ -> CommentsPage(listOf(comment("a")), false) }
        val other = FakeSource(listOf(COMMENTS), id = 2) { _, _, _, _ -> CommentsPage(listOf(comment("b")), false) }
        val matcher = CommentMatcher(
            sources = { listOf(other) },
            search = { _, _ -> SManga.create().also { it.title = "$TITLE 2" } },
        )
        val loader = loader(own, CommentFeed.Target.Manga, matcher = matcher)

        loader.open()
        waitFor("the search") { loader.state.value.let { it.loaded && !it.searching && !it.loadingMore } }

        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/a")
        other.requests.size shouldBe 0
    }

    @Test
    fun `asks another source for the chapter with the same number`() = runBlocking<Unit> {
        val own = FakeSource(listOf(CHAPTER_COMMENTS)) { _, _, _, _ -> CommentsPage(emptyList(), false) }
        val other = FakeSource(
            listOf(CHAPTER_COMMENTS),
            id = 2,
            chapters = listOf("Chapter 11" to "/b/11", "Chapter 10" to "/b/10", "Chapter 9" to "/b/9"),
        ) { _, chapter, _, _ -> CommentsPage(listOf(comment(chapter!!.url)), false) }
        val loader = loader(own, CommentFeed.Target.Chapter, matcher = matcherFinding(other))

        loader.setChapter(chapter("/a/10", number = "10"), load = true)
        waitFor("the other source") { loader.state.value.roots.isNotEmpty() }

        loader.state.value.roots.map { it.id } shouldBe listOf("2:0//b/10")
    }

    @Test
    fun `a source without the chapter has nothing on it, which is no failure`() = runBlocking<Unit> {
        val own = FakeSource(listOf(CHAPTER_COMMENTS)) { _, _, _, _ -> CommentsPage(listOf(comment("a")), false) }
        val other =
            FakeSource(listOf(CHAPTER_COMMENTS), id = 2, chapters = listOf("Chapter 1" to "/b/1")) { _, _, _, _ ->
                CommentsPage(listOf(comment("b")), false)
            }
        val loader = loader(own, CommentFeed.Target.Chapter, matcher = matcherFinding(other))

        loader.setChapter(chapter("/a/10", number = "10"), load = true)
        waitFor("both sources") { loader.state.value.let { it.loaded && !it.loadingMore } }

        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/a")
        loader.state.value.error shouldBe null
        other.requests.size shouldBe 0
    }

    @Test
    fun `shows sources alone or hides them, but never all of them`() = runBlocking<Unit> {
        val own = FakeSource(listOf(COMMENTS)) { _, _, _, _ -> CommentsPage(listOf(comment("a")), false) }
        val other = FakeSource(listOf(COMMENTS), id = 2, name = "Other") { _, _, _, _ ->
            CommentsPage(listOf(comment("b")), false)
        }
        val loader = loader(own, CommentFeed.Target.Manga, matcher = matcherFinding(other))
        loader.open()
        waitFor("both sources") { loader.state.value.roots.size == 2 }

        loader.setOriginFilter(2, TriState.ENABLED_IS)
        loader.state.value.roots.map { it.id } shouldBe listOf("2:0/b")
        loader.sourceName(loader.state.value.roots.single()) shouldBe null

        loader.setOriginFilter(2, TriState.ENABLED_NOT)
        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/a")

        loader.setOriginFilter(1, TriState.ENABLED_NOT)
        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/a")

        loader.clearOriginFilter()
        loader.state.value.roots.size shouldBe 2
    }

    @Test
    fun `names the source that failed while several are showing`() = runBlocking<Unit> {
        val own = FakeSource(listOf(COMMENTS)) { _, _, _, _ -> CommentsPage(listOf(comment("a")), false) }
        val other = FakeSource(listOf(COMMENTS), id = 2, name = "Other") { _, _, _, _ -> error("site is down") }
        val loader = loader(own, CommentFeed.Target.Manga, matcher = matcherFinding(other))

        loader.open()
        waitFor("the failure") { loader.state.value.error != null }

        loader.state.value.error?.message shouldBe "Other: site is down"
        loader.state.value.roots.map { it.id } shouldBe listOf("1:0/a")
    }

    @Test
    fun `shows another source's comments when the manga's own source has none`() = runBlocking<Unit> {
        val other = FakeSource(listOf(COMMENTS), id = 2) { _, _, _, _ -> CommentsPage(listOf(comment("b")), false) }
        val loader = create(PlainSource(), CommentFeed.Target.Manga, matcherFinding(other))!!

        loader.open()
        waitFor("the other source") { loader.state.value.roots.isNotEmpty() }

        loader.state.value.roots.map { it.id } shouldBe listOf("2:0/b")
    }

    @Test
    fun `is empty rather than loading forever when no other source has the manga`() = runBlocking<Unit> {
        val other = FakeSource(listOf(COMMENTS), id = 2) { _, _, _, _ -> CommentsPage(emptyList(), false) }
        val matcher = CommentMatcher(sources = { listOf(other) }, search = { _, _ -> null })
        val loader = create(PlainSource(), CommentFeed.Target.Manga, matcher)!!

        loader.open()
        waitFor("the search to end") { loader.state.value.isEmpty }

        loader.state.value.loading shouldBe false
    }

    private fun loader(
        source: FakeSource,
        target: CommentFeed.Target,
        manga: SManga = manga(),
        matcher: CommentMatcher? = null,
    ) = CommentsLoader(
        scope = scope,
        source = source,
        manga = manga,
        target = target,
        preferences = ReaderPreferences(InMemoryPreferenceStore()),
        matcher = matcher,
    )

    private suspend fun create(source: Source, target: CommentFeed.Target, matcher: CommentMatcher) =
        CommentsLoader.create(scope, source, manga(), target, ReaderPreferences(InMemoryPreferenceStore()), matcher)

    /** Finds the manga on [other] under the very same title. */
    private fun matcherFinding(other: Source) = CommentMatcher(
        sources = { listOf(other) },
        search = { _, title -> manga().also { it.title = title } },
    )

    // Unique, so the process-wide cache doesn't carry one test's threads into another.
    private fun manga() = SManga.create().also {
        it.url = "/${UUID.randomUUID()}"
        it.title = TITLE
    }

    private fun comment(id: String) = Comment(id = id, body = id, author = "author")

    private fun chapter(url: String, number: String? = null) = SChapter.create().also {
        it.url = url
        it.number = number
    }

    private suspend fun waitFor(what: String, condition: () -> Boolean) {
        val met = withTimeoutOrNull(5_000) {
            while (!condition()) delay(10)
            true
        }
        if (met != true) throw AssertionError("Timed out waiting for $what")
    }

    private class Request(
        val manga: SManga,
        val feed: String,
        val chapter: SChapter?,
        val page: Int,
        val parent: Comment?,
    )

    private open class PlainSource(override val id: Long = 1L, override val name: String = "Plain") : Source {
        override val supportsLatest = false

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
        override suspend fun getPageList(chapter: SChapter): List<Page> = throw UnsupportedOperationException()
    }

    private class FakeSource(
        override val commentFeeds: List<CommentFeed>,
        id: Long = 1L,
        name: String = "Fake",
        /** Names and urls, newest first, as a source lists them. */
        private val chapters: List<Pair<String, String>> = emptyList(),
        private val respond: suspend (CommentFeed, SChapter?, Int, Comment?) -> CommentsPage,
    ) : PlainSource(id, name), CommentSource {
        val requests = CopyOnWriteArrayList<Request>()

        override suspend fun getComments(
            manga: SManga,
            chapter: SChapter?,
            feed: CommentFeed,
            page: Int,
            cursor: String?,
            parent: Comment?,
        ): CommentsPage {
            requests += Request(manga, feed.key, chapter, page, parent)
            return respond(feed, chapter, page, parent)
        }

        override suspend fun getMangaUpdate(
            manga: SManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ): SMangaUpdate {
            val list = this.chapters.map { (name, url) ->
                SChapter.create().also {
                    it.name = name
                    it.url = url
                }
            }
            return SMangaUpdate(manga, list)
        }
    }

    companion object {
        private const val TITLE = "The Same Title"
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
