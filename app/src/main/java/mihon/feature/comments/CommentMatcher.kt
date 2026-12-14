package mihon.feature.comments

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.chapter.model.copyFromSChapter
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.domain.source.interactor.GetEnabledSources
import eu.kanade.tachiyomi.source.CommentSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.CommentFeed
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.feature.migration.list.search.SmartSourceSearchEngine
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.source.service.SourceManager
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes

/**
 * Finds a manga on the other enabled comment sources, so their comments can be read with its own.
 *
 * Searched for as migration does, but a result only counts when its title is the same once case and
 * punctuation are set aside: migration shows its guess to someone who confirms it, while this merges
 * comments without asking. A chapter is matched by number, recognized as the library recognizes its
 * own chapters.
 */
@SingleIn(AppScope::class)
class CommentMatcher(
    private val sources: suspend () -> List<Source>,
    private val search: suspend (Source, String) -> SManga?,
) {

    @Inject
    constructor(getEnabledSources: GetEnabledSources, sourceManager: SourceManager) : this(
        sources = {
            getEnabledSources.subscribe().first()
                .map { it.id }
                .distinct()
                .mapNotNull { sourceManager.get(it) }
        },
        search = { source, title -> SmartSourceSearchEngine(null).regularSearch(source, title)?.toSManga() },
    )

    private val matches = ConcurrentHashMap<Pair<Long, String>, Match>()
    private val chapterLists = ConcurrentHashMap<Pair<Long, String>, ChapterList>()
    private val chapterLocks = ConcurrentHashMap<Pair<Long, String>, Mutex>()

    /**
     * [manga] on every other source with comments on [target], emitted as each answers. A source
     * that fails has no match this time.
     */
    fun find(primary: Source, manga: SManga, target: CommentFeed.Target): Flow<CommentMatch> = channelFlow {
        candidates(primary, target).forEachIndexed { order, source ->
            launch { match(source, manga.title)?.let { send(CommentMatch(order, source, it)) } }
        }
    }

    /** Whether any other enabled source has comments on [target]. */
    suspend fun hasSources(primary: Source, target: CommentFeed.Target): Boolean =
        candidates(primary, target).isNotEmpty()

    private suspend fun candidates(primary: Source, target: CommentFeed.Target): List<CommentSource> =
        sources()
            .filter { it.id != primary.id }
            .filterIsInstance<CommentSource>()
            .filter { source -> source.commentFeeds.any { target in it.targets } }

    /** [source]'s chapter numbered [number], or `null` when it has none. */
    suspend fun chapter(source: Source, manga: SManga, number: Double): SChapter? {
        if (number < 0) return null
        val key = source.id to manga.url
        return chapterLocks.getOrPut(key) { Mutex() }.withLock {
            val cached = chapterLists[key]
            // A chapter missing from an old list may have been published since.
            val stale = cached == null ||
                (number !in cached.byNumber && System.currentTimeMillis() - cached.fetchedAt > MISSING_MAX_AGE)
            val list = if (stale) fetchChapters(source, manga).also { chapterLists[key] = it } else cached
            list.byNumber[number]
        }
    }

    private suspend fun fetchChapters(source: Source, manga: SManga): ChapterList {
        val chapters = withContext(Dispatchers.IO) {
            source.getMangaUpdate(manga, emptyList(), fetchDetails = false, fetchChapters = true).chapters()
        }
        val numbering = ChapterRecognition.parseChapterNumbers(
            manga.title,
            chapters.map { Chapter.create().copyFromSChapter(it) },
        )
        val byNumber = mutableMapOf<Double, SChapter>()
        chapters.zip(numbering).forEach { (chapter, recognized) ->
            val number = recognized.chapter?.let(ChapterRecognition::toDouble) ?: return@forEach
            // The first of a repeated number is the source's newest upload of it.
            byNumber.putIfAbsent(number, chapter)
        }
        return ChapterList(byNumber, System.currentTimeMillis())
    }

    private suspend fun match(source: Source, title: String): SManga? {
        val key = source.id to normalize(title)
        matches[key]?.let { return it.manga }
        val found = try {
            search(source, title)?.takeIf { sameTitle(it.title, title) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.WARN, e) { "Could not search ${source.name} for $title" }
            return null
        }
        matches[key] = Match(found)
        return found
    }

    /** A remembered search, including one that found nothing. */
    private class Match(val manga: SManga?)

    private class ChapterList(val byNumber: Map<Double, SChapter>, val fetchedAt: Long)

    companion object {
        private val MISSING_MAX_AGE = 10.minutes.inWholeMilliseconds

        fun sameTitle(a: String, b: String): Boolean = normalize(a).let { it.isNotEmpty() && it == normalize(b) }

        private fun normalize(title: String) = title.lowercase().replace(NOT_WORD, " ").trim()

        private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    }
}

/** The manga found on another source; [order] keeps sources in the same place however fast they answer. */
data class CommentMatch(val order: Int, val source: CommentSource, val manga: SManga)
