package mihon.feature.comments

import eu.kanade.tachiyomi.source.CommentSource
import eu.kanade.tachiyomi.source.model.Comment
import eu.kanade.tachiyomi.source.model.CommentFeed
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.ConcurrentHashMap

/**
 * The comments of one manga on its source: on its chapters, or on the manga itself.
 *
 * Every feed that serves [target] is fetched page by page to the end and shown as one thread,
 * ordered and filtered by the app. Asks the source one thing at a time.
 */
class CommentsLoader(
    private val scope: CoroutineScope,
    private val source: CommentSource,
    private val manga: SManga,
    private val target: CommentFeed.Target,
    val preferences: ReaderPreferences,
) {

    private val feeds = source.commentFeeds.filter { target in it.targets }

    val isSupported: Boolean get() = feeds.isNotEmpty()

    val isChapterComments: Boolean get() = target == CommentFeed.Target.Chapter

    private val mutableState = MutableStateFlow(
        CommentsState(sort = preferences.commentSort.get(), kinds = kindsOf(emptyMap())),
    )
    val state: StateFlow<CommentsState> = mutableState.asStateFlow()

    private val threads = MutableStateFlow<Map<Key, CommentThread>>(emptyMap())
    private val jobs = ConcurrentHashMap<Key, Job>()
    private val requests = Mutex()

    /** The chapter shown, or `null` for the manga's own comments. */
    @Volatile
    private var chapter: SChapter? = null

    private data class Key(val chapterUrl: String?, val feed: String)

    /** Shows [chapter]'s comments, fetching them now if [load] allows. */
    fun setChapter(chapter: SChapter, load: Boolean) {
        if (this.chapter?.url == chapter.url) return
        this.chapter = chapter
        val kept = setOfNotNull(chapter.url)
        threads.value.keys.filter { it.chapterUrl !in kept }.forEach(::drop)
        mutableState.update {
            it.copy(
                collapsed = emptySet(),
                expandedReplies = emptySet(),
                focus = null,
                error = null,
            )
        }
        publish()
        if (load) start(chapter)
    }

    /** Fetches [chapter]'s comments ahead of it being shown. */
    fun preload(chapter: SChapter) {
        if (target == CommentFeed.Target.Chapter) start(chapter)
    }

    /** Fetches what is shown, unless it already is. */
    fun open() {
        start(chapter)
    }

    fun reload() {
        feeds.forEach { feed ->
            val key = Key(chapter?.url, feed.key)
            CommentCache.remove(cacheKey(key))
            drop(key)
        }
        mutableState.update { it.copy(error = null) }
        start(chapter)
    }

    /** Carries on fetching where it stopped short: at the page limit, or after a failure. */
    fun loadMore() {
        mutableState.update { it.copy(error = null) }
        feeds.forEach { feed ->
            val key = Key(chapter?.url, feed.key)
            val thread = threads.value[key] ?: return@forEach
            if (jobs[key]?.isActive == true || !thread.hasMore) return@forEach
            update(key) { it.copy(done = false, hasMore = false, failure = null) }
            jobs[key] = scope.launch { fill(key, feed, chapter) }
        }
    }

    fun loadReplies(comment: Comment) {
        val (feed, id) = untag(comment.id) ?: return
        val key = Key(chapter?.url, feed.key)
        val thread = threads.value[key] ?: return
        if (id in thread.loadingReplies) return
        val parent = CommentTree.find(CommentTree.build(thread.comments), id) ?: return
        val page = thread.replyPages.getOrElse(id) { 0 } + 1
        val requested = chapter

        update(key) { it.copy(loadingReplies = it.loadingReplies + id) }
        scope.launch {
            fetch(feed, requested, page, thread.replyCursors[id], parent)
                .onSuccess { result ->
                    update(key) {
                        val known = CommentTree.find(CommentTree.build(it.comments), id)
                            ?.replies
                            ?.mapTo(mutableSetOf(), Comment::id)
                            .orEmpty()
                        // A page with nothing new ends the replies, whatever the site says.
                        val complete = !result.hasNextPage || result.comments.all { reply -> reply.id in known }
                        it.copy(
                            comments = CommentTree.addReplies(it.comments, id, result.comments, complete),
                            loadingReplies = it.loadingReplies - id,
                            replyPages = it.replyPages + (id to page),
                            replyCursors = it.replyCursors + (id to result.nextCursor),
                        )
                    }
                }
                .onFailure { e ->
                    logcat(LogPriority.WARN, e) { "Could not load replies to $id" }
                    update(key) { it.copy(loadingReplies = it.loadingReplies - id) }
                    mutableState.update { it.copy(error = e) }
                }
        }
    }

    fun setSort(sort: CommentSort) {
        preferences.commentSort.set(sort)
        mutableState.update { it.copy(sort = sort) }
        publish()
    }

    fun setKind(kind: CommentKind) {
        mutableState.update { it.copy(kind = kind, focus = null) }
        publish()
    }

    fun toggleCollapsed(id: String) {
        mutableState.update {
            it.copy(collapsed = if (id in it.collapsed) it.collapsed - id else it.collapsed + id)
        }
        publish()
    }

    fun toggleReplies(comment: Comment) {
        val opening = comment.id !in state.value.expandedReplies
        mutableState.update {
            val expanded = if (opening) it.expandedReplies + comment.id else it.expandedReplies - comment.id
            it.copy(expandedReplies = expanded, collapsed = it.collapsed - comment.id)
        }
        val missing = comment.replyCount > comment.replies.size
        if (opening && comment.replies.isEmpty() && missing) loadReplies(comment) else publish()
    }

    fun collapseAll() {
        mutableState.update { it.copy(collapsed = it.roots.mapTo(mutableSetOf(), Comment::id)) }
        publish()
    }

    fun expandAll() {
        mutableState.update { it.copy(collapsed = emptySet()) }
        publish()
    }

    fun focus(id: String?) {
        mutableState.update { it.copy(focus = id) }
        publish()
    }

    fun dismissError() {
        mutableState.update { it.copy(error = null) }
    }

    /** Where [comment] can be read on the site: its own page, or that of what it is about. */
    fun url(comment: Comment): String? {
        val httpSource = source as? HttpSource ?: return comment.url
        return comment.url
            ?: chapter?.let { runCatching { httpSource.getChapterUrl(it) }.getOrNull() }
            ?: siteUrl()
    }

    /** The manga's page on the site, to open in a WebView when the site won't answer the app. */
    fun siteUrl(): String? {
        val httpSource = source as? HttpSource ?: return null
        return runCatching { httpSource.getMangaUrl(manga) }.getOrNull() ?: httpSource.baseUrl
    }

    val sourceId: Long get() = source.id

    val sourceName: String get() = source.name

    private fun start(chapter: SChapter?) {
        feeds.forEach { feed ->
            val key = Key(chapter?.url, feed.key)
            if (jobs[key]?.isActive == true || threads.value[key]?.let { it.done && it.failure == null } == true) {
                return@forEach
            }
            jobs[key] = scope.launch {
                val cached = CommentCache.get(cacheKey(key))
                update(key) { cached ?: it.copy(failure = null) }
                if (cached?.done != true) fill(key, feed, chapter)
            }
        }
    }

    private suspend fun fill(key: Key, feed: CommentFeed, chapter: SChapter?) {
        val stopAfter = (threads.value[key]?.nextPage ?: 1) + PAGE_LIMIT - 1
        while (true) {
            val thread = threads.value[key] ?: CommentThread()
            val page = fetch(feed, chapter, thread.nextPage, thread.nextCursor, null).getOrElse { e ->
                logcat(LogPriority.WARN, e) { "Could not load comments of ${manga.title} from ${source.name}" }
                update(key) { it.copy(done = true, hasMore = it.loaded, failure = e) }
                return
            }
            // A page that repeats what is already here ends the thread, whatever the site says.
            val known = CommentTree.ids(thread.comments)
            val added = page.comments.filterNot { it.id in known }
            val exhausted = added.isEmpty() || !page.hasNextPage
            val capped = !exhausted && thread.nextPage >= stopAfter
            update(key) {
                it.copy(
                    comments = it.comments + added,
                    total = page.total ?: it.total,
                    loaded = true,
                    done = exhausted || capped,
                    hasMore = capped,
                    nextPage = it.nextPage + 1,
                    nextCursor = page.nextCursor,
                    failure = null,
                )
            }
            if (exhausted || capped) return
        }
    }

    private suspend fun fetch(
        feed: CommentFeed,
        chapter: SChapter?,
        page: Int,
        cursor: String?,
        parent: Comment?,
    ) = try {
        val result = requests.withLock {
            withContext(Dispatchers.IO) { source.getComments(manga, chapter, feed, page, cursor, parent) }
        }
        Result.success(result)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private fun update(key: Key, transform: (CommentThread) -> CommentThread) {
        threads.update { all -> all + (key to transform(all[key] ?: CommentThread())) }
        threads.value[key]?.let { if (it.loaded) CommentCache.put(cacheKey(key), it) }
        publish()
    }

    private fun drop(key: Key) {
        jobs.remove(key)?.cancel()
        threads.update { it - key }
    }

    private fun cacheKey(key: Key) = CommentCache.Key(source.id, manga.url, key.chapterUrl, key.feed)

    /** Derives what the sheet draws from what was fetched. Called for every change to either. */
    private fun publish() {
        val all = threads.value
        val shown = feeds.mapNotNull { feed -> all[Key(chapter?.url, feed.key)]?.let { feed to it } }
        val started = shown.isNotEmpty() || feeds.any { jobs[Key(chapter?.url, it.key)]?.isActive == true }
        val arrived = shown.any { (_, thread) -> thread.loaded }
        val done = shown.size == feeds.size && shown.all { (_, thread) -> thread.done }
        val failure = shown.firstNotNullOfOrNull { (_, thread) -> thread.failure }

        mutableState.update { current ->
            val roots = shown.flatMap { (feed, thread) ->
                CommentTree.build(thread.comments)
                    .filter { current.kind.admits(feed, it) }
                    .map { it.tagged(feed) }
            }
            val sorted = CommentTree.sortedBy(roots, current.sort.comparator)
            val loadingReplies = shown.flatMapTo(mutableSetOf()) { (feed, thread) ->
                thread.loadingReplies.map { tag(feed, it) }
            }
            // Comments that arrived since last time start folded when the user asked for that.
            val collapsed = if (preferences.collapseCommentReplies.get()) {
                val known = current.roots.mapTo(mutableSetOf(), Comment::id)
                current.collapsed + sorted.map(Comment::id).filterNot { it in known }
            } else {
                current.collapsed
            }
            val counts = shown.filter { (_, thread) -> thread.loaded }.map { (feed, thread) -> count(feed, thread) }
            val kinds = kindsOf(all)
            current.copy(
                kind = current.kind.takeIf { it == CommentKind.ALL || it in kinds } ?: CommentKind.ALL,
                kinds = kinds,
                roots = sorted,
                rows = CommentTree.flatten(
                    roots = sorted,
                    collapsed = collapsed,
                    expandedReplies = current.expandedReplies,
                    loadingReplies = loadingReplies,
                    lazyReplies = true,
                    focus = current.focus,
                ),
                collapsed = collapsed,
                loadingReplies = loadingReplies,
                loading = started && !arrived && failure == null,
                loaded = arrived,
                loadingMore = arrived && !done,
                hasMore = shown.any { (_, thread) -> thread.hasMore },
                reviewCount = counts.sumOf { it.first },
                commentCount = counts.sumOf { it.second },
                // A failure while other feeds are still on their way would stand in for their comments.
                error = failure?.takeIf { arrived || done } ?: current.error,
            )
        }
    }

    /** Reviews and comments in a loaded thread. The site's total counts both. */
    private fun count(feed: CommentFeed, thread: CommentThread): Pair<Int, Int> {
        val roots = CommentTree.build(thread.comments)
        val total = thread.total ?: CommentTree.count(roots)
        if (feed.type == CommentFeed.Type.Reviews) return total to 0
        val reviews = roots.count { CommentKind.isReview(feed, it) }
        return reviews to (total - reviews).coerceAtLeast(0)
    }

    private fun kindsOf(all: Map<Key, CommentThread>): Set<CommentKind> = feeds.flatMapTo(mutableSetOf()) { feed ->
        if (feed.type == CommentFeed.Type.Reviews) return@flatMapTo listOf(CommentKind.REVIEWS)
        val thread = all[Key(chapter?.url, feed.key)]
        val hasReviews = thread != null && CommentTree.build(thread.comments).any { CommentKind.isReview(feed, it) }
        listOfNotNull(CommentKind.COMMENTS, CommentKind.REVIEWS.takeIf { hasReviews })
    }

    /**
     * Ids are unique only within their feed, so the sheet sees them prefixed with the feed's index.
     * A feed that sends every reply with its comment has its reply counts settled at what it sent.
     */
    private fun Comment.tagged(feed: CommentFeed): Comment {
        val replies = replies.map { it.tagged(feed) }
        return copy(
            id = tag(feed, id),
            parentId = parentId?.let { tag(feed, it) },
            replies = replies,
            replyCount = if (feed.lazyReplies) maxOf(replyCount, replies.size) else replies.size,
        )
    }

    private fun tag(feed: CommentFeed, id: String) = "${feeds.indexOf(feed)}/$id"

    private fun untag(id: String): Pair<CommentFeed, String>? {
        val separator = id.indexOf('/')
        if (separator < 0) return null
        val feed = id.substring(0, separator).toIntOrNull()?.let(feeds::getOrNull) ?: return null
        return feed to id.substring(separator + 1)
    }

    companion object {
        /** Pages fetched before asking the user whether to go on. */
        private const val PAGE_LIMIT = 20
    }
}
