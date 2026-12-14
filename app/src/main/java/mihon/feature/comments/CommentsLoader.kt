package mihon.feature.comments

import eu.kanade.tachiyomi.source.CommentSource
import eu.kanade.tachiyomi.source.Source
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.preference.TriState
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterRecognition
import java.util.concurrent.ConcurrentHashMap

/**
 * The comments of one manga: on its chapters, or on the manga itself.
 *
 * They come from its own source and, through [matcher], from every other source that has the same
 * manga. Every feed of every source is fetched page by page to the end and kept as a thread of its
 * own; only what reaches the sheet is merged, ordered and filtered by the app. Asks each source one
 * thing at a time.
 */
class CommentsLoader(
    private val scope: CoroutineScope,
    private val source: Source,
    private val manga: SManga,
    private val target: CommentFeed.Target,
    val preferences: ReaderPreferences,
    private val matcher: CommentMatcher? = null,
) {

    private val own = (source as? CommentSource)
        ?.let { Origin(it, manga, order = -1) }
        ?.takeIf { it.feeds.isNotEmpty() }

    /** The manga's own source first, then whatever [matcher] found, in the order the sources are listed. */
    private val origins = MutableStateFlow(listOfNotNull(own))

    val isChapterComments: Boolean get() = target == CommentFeed.Target.Chapter

    private val mutableState = MutableStateFlow(CommentsState(sort = preferences.commentSort.get()))
    val state: StateFlow<CommentsState> = mutableState.asStateFlow()

    private val threads = MutableStateFlow<Map<Key, CommentThread>>(emptyMap())

    private val previews = MutableStateFlow<Map<String, CommentsState>>(emptyMap())

    /** The chapters whose threads are kept, newest first: the one shown, the one before and the one ahead. */
    private val kept = ArrayDeque<String>()
    private val jobs = ConcurrentHashMap<Key, Job>()

    /** The chapter shown, or `null` for the manga's own comments. */
    @Volatile
    private var chapter: SChapter? = null

    /** What has been asked for, so a source found later fetches it too. */
    private val wantedChapters = ConcurrentHashMap<String, SChapter>()

    @Volatile
    private var wantedManga = false

    @Volatile
    private var matchJob: Job? = null

    @Volatile
    private var searched = false

    /** A thread is kept per source, per chapter of the manga's own source, per feed. */
    private data class Key(val source: Long, val chapterUrl: String?, val feed: String)

    private inner class Origin(val source: CommentSource, val manga: SManga, val order: Int) {
        val feeds = source.commentFeeds.filter { target in it.targets }
        val lock = Mutex()
    }

    /** Shows [chapter]'s comments, fetching them now if [load] allows. */
    fun setChapter(chapter: SChapter, load: Boolean) {
        if (this.chapter?.url == chapter.url) return
        this.chapter = chapter
        keep(chapter.url)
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
        if (target != CommentFeed.Target.Chapter) return
        keep(chapter.url)
        start(chapter)
    }

    /**
     * What [chapterUrl]'s end shows of its comments, whichever chapter the sheet is on, or `null`
     * once the chapter is too far back to keep.
     */
    fun preview(chapterUrl: String): Flow<CommentsState?> =
        previews.map { it[chapterUrl] }.distinctUntilChanged()

    /** Keeps [chapterUrl]'s threads, letting go of those of the chapters furthest back. */
    @Synchronized
    private fun keep(chapterUrl: String) {
        kept.remove(chapterUrl)
        kept.addFirst(chapterUrl)
        while (kept.size > KEPT_CHAPTERS) {
            val gone = kept.removeLast()
            wantedChapters.remove(gone)
            threads.value.keys.filter { it.chapterUrl == gone }.forEach(::drop)
        }
    }

    /** Fetches what is shown, unless it already is. */
    fun open() {
        start(chapter)
    }

    fun reload() {
        drains().forEach { (origin, feed) ->
            val key = key(origin, feed, chapter)
            CommentCache.remove(cacheKey(origin, key))
            drop(key)
        }
        mutableState.update { it.copy(error = null) }
        start(chapter)
    }

    /** Carries on fetching where it stopped short: at the page limit, or after a failure. */
    fun loadMore() {
        mutableState.update { it.copy(error = null) }
        val shown = chapter
        drains().forEach { (origin, feed) ->
            val key = key(origin, feed, shown)
            val thread = threads.value[key] ?: return@forEach
            if (jobs[key]?.isActive == true || !thread.hasMore) return@forEach
            update(origin, key) { it.copy(done = false, hasMore = false, failure = null) }
            jobs[key] = scope.launch { fill(origin, feed, key, shown) }
        }
    }

    fun loadReplies(comment: Comment) {
        val (origin, feed, id) = untag(comment.id) ?: return
        val shown = chapter
        val key = key(origin, feed, shown)
        val thread = threads.value[key] ?: return
        if (id in thread.loadingReplies) return
        val parent = CommentTree.find(CommentTree.build(thread.comments), id) ?: return
        val page = thread.replyPages.getOrElse(id) { 0 } + 1

        update(origin, key) { it.copy(loadingReplies = it.loadingReplies + id) }
        scope.launch {
            val result = chapterOf(origin, shown).mapCatching { requested ->
                fetch(origin, feed, requested, page, thread.replyCursors[id], parent).getOrThrow()
            }
            result
                .onSuccess { replies ->
                    update(origin, key) {
                        val known = CommentTree.find(CommentTree.build(it.comments), id)
                            ?.replies
                            ?.mapTo(mutableSetOf(), Comment::id)
                            .orEmpty()
                        // A page with nothing new ends the replies, whatever the site says.
                        val complete = !replies.hasNextPage || replies.comments.all { reply -> reply.id in known }
                        it.copy(
                            comments = CommentTree.addReplies(it.comments, id, replies.comments, complete),
                            loadingReplies = it.loadingReplies - id,
                            replyPages = it.replyPages + (id to page),
                            replyCursors = it.replyCursors + (id to replies.nextCursor),
                        )
                    }
                }
                .onFailure { e ->
                    logcat(LogPriority.WARN, e) { "Could not load replies to $id" }
                    update(origin, key) { it.copy(loadingReplies = it.loadingReplies - id) }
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

    fun setOriginFilter(id: Long, filter: TriState) {
        val current = state.value
        val next = if (filter == TriState.DISABLED) {
            current.originFilter - id
        } else {
            current.originFilter + (id to filter)
        }
        // Hiding every source would leave nothing to show and no way to tell why.
        val filtered = current.copy(originFilter = next)
        if (origins.value.none { filtered.shows(it.source.id) }) return
        mutableState.update { it.copy(originFilter = next, focus = null) }
        publish()
    }

    fun clearOriginFilter() {
        mutableState.update { it.copy(originFilter = emptyMap(), focus = null) }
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

    /** The source [comment] came from, unless every comment shown comes from one source. */
    fun sourceName(comment: Comment): String? {
        val current = state.value
        if (origins.value.count { current.shows(it.source.id) } < 2) return null
        return untag(comment.id)?.first?.source?.name
    }

    /** Where [comment] can be read on its site: its own page, or that of what it is about. */
    fun url(comment: Comment): String? {
        val origin = untag(comment.id)?.first ?: return comment.url
        val httpSource = origin.source as? HttpSource ?: return comment.url
        val chapterUrl = chapter
            ?.takeIf { origin === own }
            ?.let { runCatching { httpSource.getChapterUrl(it) }.getOrNull() }
        return comment.url ?: chapterUrl ?: siteUrl(origin)
    }

    /** The site [comment] came from, which the pictures in it may only load with as Referer. */
    fun siteOf(comment: Comment): String? = untag(comment.id)?.first?.let(::siteUrl)

    /** The manga's page on its own site, to open in a WebView when the site won't answer the app. */
    fun siteUrl(): String? = own?.let(::siteUrl)

    private fun siteUrl(origin: Origin): String? {
        val httpSource = origin.source as? HttpSource ?: return null
        return runCatching { httpSource.getMangaUrl(origin.manga) }.getOrNull() ?: httpSource.baseUrl
    }

    val sourceId: Long get() = source.id

    val sourceName: String get() = source.name

    private fun drains(): List<Pair<Origin, CommentFeed>> =
        origins.value.flatMap { origin -> origin.feeds.map { origin to it } }

    private fun key(origin: Origin, feed: CommentFeed, chapter: SChapter?) = key(origin, feed, chapter?.url)

    private fun key(origin: Origin, feed: CommentFeed, chapterUrl: String?) =
        Key(origin.source.id, chapterUrl, feed.key)

    private fun start(chapter: SChapter?) {
        if (chapter != null) wantedChapters[chapter.url] = chapter else wantedManga = true
        origins.value.forEach { start(it, chapter) }
        match()
    }

    private fun start(origin: Origin, chapter: SChapter?) {
        origin.feeds.forEach { feed ->
            val key = key(origin, feed, chapter)
            if (jobs[key]?.isActive == true || threads.value[key]?.let { it.done && it.failure == null } == true) {
                return@forEach
            }
            jobs[key] = scope.launch {
                val cached = CommentCache.get(cacheKey(origin, key))
                update(origin, key) { cached ?: it.copy(failure = null) }
                if (cached?.done != true) fill(origin, feed, key, chapter)
            }
        }
    }

    /** Looks for the manga on the other sources once something is first fetched, not when the screen opens. */
    private fun match() {
        val matcher = matcher ?: return
        if (matchJob != null) return
        mutableState.update { it.copy(searching = true) }
        matchJob = scope.launch {
            try {
                matcher.find(source, manga, target).collect { match ->
                    val origin = Origin(match.source, match.manga, match.order)
                    origins.update { (it + origin).sortedBy(Origin::order) }
                    if (wantedManga) start(origin, null)
                    wantedChapters.values.forEach { start(origin, it) }
                    publish()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logcat(LogPriority.WARN, e) { "Could not look for ${manga.title} on the other sources" }
            } finally {
                searched = true
                mutableState.update { it.copy(searching = false) }
                publish()
            }
        }
        publish()
    }

    /** What to ask [origin] about: the chapter itself on the manga's own source, the same number elsewhere. */
    private suspend fun chapterOf(origin: Origin, chapter: SChapter?): Result<SChapter?> {
        if (chapter == null || origin === own) return Result.success(chapter)
        val matcher = matcher ?: return Result.success(null)
        val number = chapter.number
            ?.takeIf { it != Chapter.NAN }
            ?.let(ChapterRecognition::toDouble)
            ?: return Result.success(null)
        return attempt { matcher.chapter(origin.source, origin.manga, number) }
    }

    private suspend fun fill(origin: Origin, feed: CommentFeed, key: Key, chapter: SChapter?) {
        val requested = chapterOf(origin, chapter).getOrElse { e ->
            fail(origin, key, e)
            return
        }
        if (chapter != null && requested == null) {
            // That source hasn't got this chapter, so it has nothing to say about it.
            update(origin, key) { it.copy(loaded = true, done = true) }
            return
        }
        val stopAfter = (threads.value[key]?.nextPage ?: 1) + PAGE_LIMIT - 1
        while (true) {
            val thread = threads.value[key] ?: CommentThread()
            val page = fetch(origin, feed, requested, thread.nextPage, thread.nextCursor, null).getOrElse { e ->
                fail(origin, key, e)
                return
            }
            // A page that repeats what is already here ends the thread, whatever the site says.
            val known = CommentTree.ids(thread.comments)
            val added = page.comments.filterNot { it.id in known }
            val exhausted = added.isEmpty() || !page.hasNextPage
            val capped = !exhausted && thread.nextPage >= stopAfter
            update(origin, key) {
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

    private fun fail(origin: Origin, key: Key, e: Throwable) {
        logcat(LogPriority.WARN, e) { "Could not load comments of ${origin.manga.title} from ${origin.source.name}" }
        update(origin, key) { it.copy(done = true, hasMore = it.loaded, failure = e) }
    }

    private suspend fun fetch(
        origin: Origin,
        feed: CommentFeed,
        chapter: SChapter?,
        page: Int,
        cursor: String?,
        parent: Comment?,
    ) = attempt {
        origin.lock.withLock {
            withContext(Dispatchers.IO) {
                origin.source.getComments(origin.manga, chapter, feed, page, cursor, parent)
            }
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private fun update(origin: Origin, key: Key, transform: (CommentThread) -> CommentThread) {
        threads.update { all -> all + (key to transform(all[key] ?: CommentThread())) }
        threads.value[key]?.let { if (it.loaded) CommentCache.put(cacheKey(origin, key), it) }
        publish()
    }

    private fun drop(key: Key) {
        jobs.remove(key)?.cancel()
        threads.update { it - key }
    }

    private fun cacheKey(origin: Origin, key: Key) =
        CommentCache.Key(origin.source.id, origin.manga.url, key.chapterUrl, key.feed)

    /** Derives what the sheet draws from what was fetched. Called for every change to either. */
    private fun publish() {
        val all = threads.value
        val shownChapter = chapter
        val drains = drains()
        val noSources = drains.isEmpty() && searched

        mutableState.update { current ->
            val visible = drains.filter { (origin, _) -> current.shows(origin.source.id) }
            val shown = visible.mapNotNull { (origin, feed) ->
                all[key(origin, feed, shownChapter)]?.let { Triple(origin, feed, it) }
            }
            val started = shown.isNotEmpty() ||
                visible.any { (origin, feed) -> jobs[key(origin, feed, shownChapter)]?.isActive == true }
            val arrived = shown.any { (_, _, thread) -> thread.loaded } || noSources
            val done = shown.size == visible.size && shown.all { (_, _, thread) -> thread.done }
            val failed = shown.firstOrNull { (_, _, thread) -> thread.failure != null }
            val failure = failed?.let { (origin, _, thread) ->
                failureOf(origin, thread.failure!!, named = visible.distinctBy { it.first }.size > 1)
            }

            val roots = shown.flatMap { (origin, feed, thread) ->
                CommentTree.build(thread.comments)
                    .filter { current.kind.admits(feed, it) }
                    .map { it.tagged(origin, feed) }
            }
            val sorted = CommentTree.sortedBy(roots, current.sort.comparator)
            val loadingReplies = shown.flatMapTo(mutableSetOf()) { (origin, feed, thread) ->
                thread.loadingReplies.map { tag(origin, feed, it) }
            }
            // Comments that arrived since last time start folded when the user asked for that.
            val collapsed = if (preferences.collapseCommentReplies.get()) {
                val known = current.roots.mapTo(mutableSetOf(), Comment::id)
                current.collapsed + sorted.map(Comment::id).filterNot { it in known }
            } else {
                current.collapsed
            }
            val counts = shown.filter { (_, _, thread) -> thread.loaded }
                .map { (_, feed, thread) -> count(feed, thread) }
            val kinds = kindsOf(visible, all, shownChapter?.url)
            val settled = done && !current.searching
            current.copy(
                kind = current.kind.takeIf { it == CommentKind.ALL || it in kinds } ?: CommentKind.ALL,
                kinds = kinds,
                origins = origins.value.map { describe(it, all, shownChapter) },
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
                loading = (started || current.searching) && !arrived && failure == null,
                loaded = arrived,
                loadingMore = arrived && !settled,
                hasMore = shown.any { (_, _, thread) -> thread.hasMore },
                reviewCount = counts.sumOf { it.first },
                commentCount = counts.sumOf { it.second },
                // A failure while other feeds are still on their way would stand in for their comments.
                error = failure?.takeIf { arrived || settled } ?: current.error,
            )
        }
        if (target == CommentFeed.Target.Chapter) {
            val current = state.value
            val urls = synchronized(this) { kept.toList() }
            previews.value = urls.associateWith { summary(it, current, all, drains, noSources) }
        }
    }

    /** A chapter's comments in brief, as its end previews them, in the sheet's choice of sources. */
    private fun summary(
        chapterUrl: String,
        current: CommentsState,
        all: Map<Key, CommentThread>,
        drains: List<Pair<Origin, CommentFeed>>,
        noSources: Boolean,
    ): CommentsState {
        val visible = drains.filter { (origin, _) -> current.shows(origin.source.id) }
        val shown = visible.mapNotNull { (origin, feed) ->
            all[key(origin, feed, chapterUrl)]?.let { Triple(origin, feed, it) }
        }
        val started = shown.isNotEmpty() ||
            visible.any { (origin, feed) -> jobs[key(origin, feed, chapterUrl)]?.isActive == true }
        val arrived = shown.any { (_, _, thread) -> thread.loaded } || noSources
        val failure = shown.firstNotNullOfOrNull { (_, _, thread) -> thread.failure }
        val counts = shown.filter { (_, _, thread) -> thread.loaded }
            .map { (_, feed, thread) -> count(feed, thread) }
        return CommentsState(
            kinds = kindsOf(visible, all, chapterUrl),
            roots = shown.flatMap { (origin, feed, thread) ->
                CommentTree.build(thread.comments).map { it.tagged(origin, feed) }
            },
            loading = (started || current.searching) && !arrived && failure == null,
            loaded = arrived,
            reviewCount = counts.sumOf { it.first },
            commentCount = counts.sumOf { it.second },
            error = failure,
        )
    }

    /** A failure as the sheet reports it: prefixed by whose it was while several sources are showing. */
    private fun failureOf(origin: Origin, failure: Throwable, named: Boolean): Throwable {
        if (!named) return failure
        val message = failure.message?.takeIf { it.isNotBlank() } ?: failure::class.simpleName
        return Exception("${origin.source.name}: $message", failure)
    }

    private fun describe(origin: Origin, all: Map<Key, CommentThread>, chapter: SChapter?): CommentOrigin {
        val loaded = origin.feeds.mapNotNull { feed -> all[key(origin, feed, chapter)]?.takeIf { it.loaded } }
        val count = loaded.takeIf { it.isNotEmpty() }?.sumOf { CommentTree.count(CommentTree.build(it.comments)) }
        return CommentOrigin(origin.source.id, origin.source.name, count)
    }

    /** Reviews and comments in a loaded thread. The site's total counts both. */
    private fun count(feed: CommentFeed, thread: CommentThread): Pair<Int, Int> {
        val roots = CommentTree.build(thread.comments)
        val total = thread.total ?: CommentTree.count(roots)
        if (feed.type == CommentFeed.Type.Reviews) return total to 0
        val reviews = roots.count { CommentKind.isReview(feed, it) }
        return reviews to (total - reviews).coerceAtLeast(0)
    }

    private fun kindsOf(
        drains: List<Pair<Origin, CommentFeed>>,
        all: Map<Key, CommentThread>,
        chapterUrl: String?,
    ): Set<CommentKind> = drains.flatMapTo(mutableSetOf()) { (origin, feed) ->
        if (feed.type == CommentFeed.Type.Reviews) return@flatMapTo listOf(CommentKind.REVIEWS)
        val thread = all[key(origin, feed, chapterUrl)]
        val hasReviews = thread != null && CommentTree.build(thread.comments).any { CommentKind.isReview(feed, it) }
        listOfNotNull(CommentKind.COMMENTS, CommentKind.REVIEWS.takeIf { hasReviews })
    }

    /**
     * Ids are unique only within their feed on their source, so the sheet sees them prefixed with
     * both. A feed that sends every reply with its comment has its reply counts settled at what it sent.
     */
    private fun Comment.tagged(origin: Origin, feed: CommentFeed): Comment {
        val replies = replies.map { it.tagged(origin, feed) }
        return copy(
            id = tag(origin, feed, id),
            parentId = parentId?.let { tag(origin, feed, it) },
            replies = replies,
            replyCount = if (feed.lazyReplies) maxOf(replyCount, replies.size) else replies.size,
        )
    }

    private fun tag(origin: Origin, feed: CommentFeed, id: String) =
        "${origin.source.id}:${origin.feeds.indexOf(feed)}/$id"

    private fun untag(id: String): Triple<Origin, CommentFeed, String>? {
        val separator = id.indexOf('/')
        if (separator < 0) return null
        val prefix = id.substring(0, separator)
        val sourceId = prefix.substringBefore(':').toLongOrNull() ?: return null
        val origin = origins.value.firstOrNull { it.source.id == sourceId } ?: return null
        val feed = prefix.substringAfter(':').toIntOrNull()?.let(origin.feeds::getOrNull) ?: return null
        return Triple(origin, feed, id.substring(separator + 1))
    }

    companion object {
        /** Pages fetched before asking the user whether to go on. */
        private const val PAGE_LIMIT = 20

        private const val KEPT_CHAPTERS = 3

        /** The comments of [manga] on [target], or `null` when no enabled source has any. */
        suspend fun create(
            scope: CoroutineScope,
            source: Source,
            manga: SManga,
            target: CommentFeed.Target,
            preferences: ReaderPreferences,
            matcher: CommentMatcher?,
        ): CommentsLoader? {
            val hasOwn = (source as? CommentSource)?.commentFeeds.orEmpty().any { target in it.targets }
            if (!hasOwn && matcher?.hasSources(source, target) != true) return null
            return CommentsLoader(scope, source, manga, target, preferences, matcher)
        }
    }
}
