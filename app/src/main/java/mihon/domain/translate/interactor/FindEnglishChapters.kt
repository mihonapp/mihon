package mihon.domain.translate.interactor

import com.aallam.similarity.NormalizedLevenshtein
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import mihon.domain.source.interactor.UpdateMangaFromRemote
import mihon.domain.translate.model.findSameChapter
import mihon.domain.translate.model.isEnglishLanguage
import mihon.domain.translate.repository.TapToTranslateRepository
import mihon.feature.migration.list.search.SmartSourceSearchEngine
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class EnglishChapters(val manga: Manga, val chapters: List<Chapter>)

/**
 * Finds the English version of chapters. An entry without a chosen English version gets the one with a matching title
 * from the installed English sources.
 */
@Inject
@SingleIn(AppScope::class)
class FindEnglishChapters(
    private val repository: TapToTranslateRepository,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
) {
    private val mutex = Mutex()
    private val titleSimilarity = NormalizedLevenshtein()

    // Downloading a whole series would otherwise ask the source again for every chapter that isn't out in English
    private val lastSearches = mutableMapOf<Long, TimeMark>()
    private val lastUpdates = mutableMapOf<Long, TimeMark>()

    /** The English versions of [originals], all chapters of [manga]. Null if there are none. */
    suspend fun await(manga: Manga, originals: List<Chapter>): EnglishChapters? = mutex.withLock {
        val englishManga = getEnglishManga(manga) ?: return null
        var found = findStoredChapters(englishManga, originals)
        if (found.size < originals.size && lastUpdates.startAttempt(englishManga.id)) {
            val update = updateMangaFromRemote(
                manga = englishManga,
                updateDetails = !englishManga.initialized,
                updateChapters = true,
            )
            if (update.isFailure) lastUpdates.remove(englishManga.id)
            found = findStoredChapters(englishManga, originals)
        }
        if (found.isEmpty()) return null
        // The update can change the title, which downloads are stored under
        EnglishChapters(getManga.await(englishManga.id) ?: englishManga, found.distinct())
    }

    private suspend fun findStoredChapters(englishManga: Manga, originals: List<Chapter>): List<Chapter> {
        val englishChapters = getChaptersByMangaId.await(englishManga.id)
        return originals.mapNotNull(englishChapters::findSameChapter)
    }

    private suspend fun getEnglishManga(manga: Manga): Manga? {
        repository.getChoice(manga.id).englishMangaId?.let { return getManga.await(it) }
        if (!lastSearches.startAttempt(manga.id)) return null
        return getEnglishSources()
            .firstNotNullOfOrNull { source ->
                try {
                    searchIn(source, manga)
                } catch (_: TimeoutCancellationException) {
                    // A slow connection doesn't mean there is none
                    lastSearches.remove(manga.id)
                    null
                }
            }
            ?.let { networkToLocalManga(it) }
            ?.also { repository.setEnglishManga(manga.id, it.id) }
    }

    private suspend fun getEnglishSources(): List<Source> {
        val disabledSources = sourcePreferences.disabledSources.get()
        val pinnedSources = sourcePreferences.pinnedSources.get()
        return sourceManager.getAll()
            .filter { it is HttpSource && isEnglishLanguage(it.legacyLang) && "${it.id}" !in disabledSources }
            .sortedBy { "${it.id}" !in pinnedSources }
    }

    private suspend fun searchIn(source: Source, manga: Manga): Manga? {
        return withTimeout(SEARCH_TIMEOUT) {
            SmartSourceSearchEngine(extraSearchParams = null)
                .search(source, manga, deepSearchMode = false)
                // The engine accepts a single result whatever its title is
                ?.takeIf { hasSameTitle(manga, it) }
        }
    }

    private fun hasSameTitle(manga: Manga, other: Manga): Boolean {
        val otherTitles = other.normalizedTitles()
        return manga.normalizedTitles().any { title ->
            otherTitles.any { titleSimilarity.similarity(title, it) >= MIN_TITLE_SIMILARITY }
        }
    }

    private fun Manga.normalizedTitles() = (altTitles + title)
        .map { title -> title.lowercase().filter { it.isLetterOrDigit() } }
        .filter { it.isNotEmpty() }

    private fun MutableMap<Long, TimeMark>.startAttempt(id: Long): Boolean {
        if (get(id)?.let { it.elapsedNow() < RETRY_DELAY } == true) return false
        put(id, TimeSource.Monotonic.markNow())
        return true
    }
}

private const val MIN_TITLE_SIMILARITY = 0.75
private val SEARCH_TIMEOUT = 15.seconds
private val RETRY_DELAY = 15.minutes
