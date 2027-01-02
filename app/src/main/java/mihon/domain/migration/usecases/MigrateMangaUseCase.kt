package mihon.domain.migration.usecases

import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.interactor.GetIncludedLanguages
import eu.kanade.domain.manga.interactor.SetIncludedLanguages
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.hasCustomCover
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import mihon.domain.migration.models.MigrationFlag
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack
import kotlin.time.Clock

@Inject
class MigrateMangaUseCase(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val sourcePreferences: SourcePreferences,
    private val trackerManager: TrackerManager,
    private val sourceManager: SourceManager,
    private val downloadManager: DownloadManager,
    private val updateManga: UpdateManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val updateChapter: UpdateChapter,
    private val getCategories: GetCategories,
    private val setMangaCategories: SetMangaCategories,
    private val getTracks: GetTracks,
    private val upsertTrack: UpsertTrack,
    private val coverCache: CoverCache,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val getIncludedLanguages: GetIncludedLanguages,
    private val setIncludedLanguages: SetIncludedLanguages,
) {
    private val enhancedServices by lazy { trackerManager.trackers.filterIsInstance<EnhancedTracker>() }

    suspend operator fun invoke(current: Manga, target: Manga, replace: Boolean) {
        val targetSource = sourceManager.get(target.source) ?: return
        val currentSource = sourceManager.get(current.source)
        val flags = sourcePreferences.migrationFlags.get()

        try {
            val _ = updateMangaFromRemote(target, updateChapters = true).getOrThrow()

            // Update chapters read, bookmark and dateFetch
            if (MigrationFlag.CHAPTER in flags) {
                val prevMangaChapters = getChaptersByMangaId.await(current.id)
                val mangaChapters = getChaptersByMangaId.await(target.id)
                val chapterUpdates = migrateChapters(prevMangaChapters, mangaChapters)
                updateChapter.awaitAll(chapterUpdates)
            }

            // Update categories
            if (MigrationFlag.CATEGORY in flags) {
                val categoryIds = getCategories.await(current.id).map { it.id }
                setMangaCategories.await(target.id, categoryIds)
            }

            // Update track
            getTracks.await(current.id).mapNotNull { track ->
                val updatedTrack = track.copy(mangaId = target.id)

                val service = enhancedServices
                    .firstOrNull { it.isTrackFrom(updatedTrack, current, currentSource) }

                if (service != null) {
                    service.migrateTrack(updatedTrack, target, targetSource)
                } else {
                    updatedTrack
                }
            }
                .takeIf { it.isNotEmpty() }
                ?.let { upsertTrack.awaitAll(it) }

            // Delete downloaded
            if (MigrationFlag.REMOVE_DOWNLOAD in flags && currentSource != null) {
                // Not awaited, so a slow storage delete doesn't hold up the migration
                scope.launch { downloadManager.deleteManga(current, currentSource) }
            }

            // Update custom cover (recheck if custom cover exists)
            if (MigrationFlag.CUSTOM_COVER in flags && current.hasCustomCover(coverCache)) {
                coverCache.getCustomCoverFile(current.id).inputStream().use {
                    coverCache.setCustomCoverToCache(target, it)
                }
            }

            val currentMangaUpdate = MangaUpdate(current.id) {
                favoriteAt = null
            }
                .takeIf { replace }
            val targetMangaUpdate = MangaUpdate(target.id) {
                favoriteAt = current.favoriteAt?.takeIf { replace } ?: Clock.System.now()
                chapterFlags = current.chapterFlags
                viewerFlags = current.viewerFlags
                if (MigrationFlag.NOTES in flags) notes = current.notes
            }

            updateManga.awaitAll(listOfNotNull(currentMangaUpdate, targetMangaUpdate))

            val includedLanguages = getIncludedLanguages.await(current.id)
            if (includedLanguages.isNotEmpty()) {
                val targetLanguages = getChaptersByMangaId.await(target.id)
                    .mapNotNullTo(mutableSetOf()) { it.language }
                val matchingLanguages = includedLanguages.intersect(targetLanguages)
                if (matchingLanguages.isNotEmpty()) {
                    setIncludedLanguages.await(target.id, matchingLanguages)
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
        }
    }
}

internal fun migrateChapters(
    prevChapters: List<Chapter>,
    targetChapters: List<Chapter>,
): List<ChapterUpdate> {
    val readChapters = prevChapters.filter { it.read }
    val maxVolumeRead = readChapters
        .mapNotNull { it.volume }
        .maxOrNull()
    val maxChapterRead = readChapters
        .mapNotNull { it.number }
        .maxOrNull()
    val numberedVolumes = targetChapters
        .filter { it.number != null }
        .mapNotNullTo(mutableSetOf()) { it.volume }

    return targetChapters.mapNotNull { targetChapter ->
        val volume = targetChapter.volume
        val number = targetChapter.number
        if (number == null && (volume == null || volume in numberedVolumes)) return@mapNotNull null

        val prevChapter = if (number != null) {
            prevChapters.find { it.isDuplicateOf(targetChapter) }
        } else {
            prevChapters.find { it.number == null && it.volume == volume }
        }

        val isRead = when {
            number != null && maxChapterRead != null -> number <= maxChapterRead
            volume != null && maxVolumeRead != null -> {
                volume < maxVolumeRead ||
                    (volume == maxVolumeRead && prevChapters.none { it.volume == volume && !it.read })
            }
            else -> false
        }

        if (prevChapter == null && !isRead) return@mapNotNull null

        ChapterUpdate(targetChapter.id) {
            if (prevChapter != null) {
                dateFetch = prevChapter.dateFetch
                bookmark = prevChapter.bookmark
            }
            if (isRead) {
                read = true
            }
        }
    }
}
