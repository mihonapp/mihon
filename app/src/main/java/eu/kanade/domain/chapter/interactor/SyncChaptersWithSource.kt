package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.chapter.model.copyFromSChapter
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.manga.interactor.GetExcludedScanlators
import eu.kanade.domain.manga.interactor.GetIncludedLanguages
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import tachiyomi.data.chapter.ChapterSanitizer
import tachiyomi.domain.chapter.interactor.ShouldUpdateDbChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterRemoteUpdate
import tachiyomi.domain.chapter.model.ChapterRemoval
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.chapter.model.NoChaptersException
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.isLocal
import java.lang.Long.max
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@Inject
class SyncChaptersWithSource(
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
    private val chapterRepository: ChapterRepository,
    private val shouldUpdateDbChapter: ShouldUpdateDbChapter,
    private val updateManga: UpdateManga,
    private val getExcludedScanlators: GetExcludedScanlators,
    private val getIncludedLanguages: GetIncludedLanguages,
    private val libraryPreferences: LibraryPreferences,
) {

    /**
     * Method to synchronize db chapters with source ones
     *
     * @param rawSourceChapters the chapters from the source.
     * @param manga the manga the chapters belong to.
     * @param source the source the manga belongs to.
     * @return Newly released chapters: added ones that can be read, and ones that opened since
     */
    suspend fun await(
        rawSourceChapters: List<SChapter>,
        manga: Manga,
        source: Source,
        manualFetch: Boolean = false,
        fetchWindow: ClosedRange<LocalDate>? = null,
    ): List<Chapter> {
        if (rawSourceChapters.isEmpty() && !source.isLocal()) {
            throw NoChaptersException()
        }

        val timeZone = TimeZoneContext.System.currentTimeZone()
        val nowInstant = Clock.System.now()
        val now = nowInstant.toLocalDateTime(timeZone)

        val sourceChapters = rawSourceChapters
            .distinctBy { it.url }
            .mapIndexed { i, sChapter ->
                Chapter.create()
                    .copyFromSChapter(sChapter)
                    .copy(
                        name = with(ChapterSanitizer) { sChapter.name.sanitize(manga.title) },
                        mangaId = manga.id,
                        sourceOrder = i.toLong(),
                        language = sChapter.language?.ifEmpty { null }?.lowercase() ?: manga.language,
                    )
            }

        val dbChapters = chapterRepository.getChapterByMangaId(manga.id)
        val dbChaptersByUrl = dbChapters.associateBy { it.url }

        val newChapters = mutableListOf<Chapter>()
        val updatedChapters = mutableListOf<ChapterRemoteUpdate>()
        val openedChapters = mutableListOf<Chapter>()

        // Used to not set upload date of older chapters
        // to a higher value than newer chapters
        var maxSeenUploadDate: Instant? = null

        // Update metadata from source if necessary.
        val preparedChapters = if (source is HttpSource) {
            val sManga = manga.toSManga()
            sourceChapters.map { chapter ->
                val sChapter = chapter.toSChapter()
                @Suppress("DEPRECATION")
                source.prepareNewChapter(sChapter, sManga)
                chapter.copyFromSChapter(sChapter)
            }
        } else {
            sourceChapters
        }

        // Recognize chapter numbers, from the whole list since names alone don't always tell.
        val recognizedChapters = ChapterRecognition.parseChapterNumbers(manga.title, preparedChapters)

        val incoming = recognizedChapters.distinctBy { it.url }
        val sourceUrls = incoming.mapTo(mutableSetOf()) { it.url }
        val removedChapters = dbChapters.filter { !it.removed && it.url !in sourceUrls }

        val removedUpdates = mutableListOf<ChapterRemoval>()
        val orderedChapters = if (removedChapters.isEmpty() && dbChapters.none { it.removed }) {
            incoming
        } else {
            mergeRemovedIntoSourceOrder(dbChapters, incoming, sourceUrls)
        }
        for ((index, entry) in orderedChapters.withIndex()) {
            val order = index.toLong()
            if (entry.url !in sourceUrls) {
                if (!entry.removed || entry.sourceOrder != order) {
                    removedUpdates.add(ChapterRemoval(id = entry.id, sourceOrder = order))
                }
                continue
            }

            val chapter = if (entry.sourceOrder == order) entry else entry.copy(sourceOrder = order)
            val dbChapter = dbChaptersByUrl[chapter.url]

            if (dbChapter == null) {
                val toAddChapter = if (chapter.dateUpload == null) {
                    chapter.copy(dateUpload = maxSeenUploadDate ?: nowInstant)
                } else {
                    maxSeenUploadDate = listOfNotNull(maxSeenUploadDate, chapter.dateUpload).maxOrNull()
                    chapter
                }
                newChapters.add(toAddChapter)
            } else {
                val isOpened = !dbChapter.read &&
                    dbChapter.contentAccess.isLockedAt(dbChapter.dateFetch) &&
                    chapter.contentAccess != ContentAccess.Unlocked &&
                    !chapter.contentAccess.isLockedAt(nowInstant)
                if (isOpened) {
                    openedChapters += chapter.copy(
                        id = dbChapter.id,
                        bookmark = dbChapter.bookmark,
                        lastPageRead = dbChapter.lastPageRead,
                        dateFetch = nowInstant,
                    )
                }

                if (isOpened || shouldUpdateDbChapter.await(dbChapter, chapter)) {
                    val shouldRenameChapter = downloadProvider.isChapterDirNameChanged(dbChapter, chapter) &&
                        downloadManager.isChapterDownloaded(
                            dbChapter.name,
                            dbChapter.scanlator,
                            dbChapter.url,
                            manga.title,
                            manga.source,
                        )

                    if (shouldRenameChapter) {
                        downloadManager.renameChapter(source, manga, dbChapter, chapter)
                    }

                    updatedChapters.add(
                        ChapterRemoteUpdate(
                            id = dbChapter.id,
                            name = chapter.name,
                            volume = chapter.volume,
                            number = chapter.number,
                            scanlators = chapter.scanlators,
                            language = chapter.language,
                            contentAccess = chapter.contentAccess,
                            note = chapter.note,
                            thumbnail = chapter.thumbnail,
                            stats = chapter.stats,
                            hasMusic = chapter.hasMusic,
                            sourceOrder = chapter.sourceOrder,
                            dateUpload = chapter.dateUpload,
                            memo = chapter.memo,
                            dateFetch = nowInstant.takeIf { isOpened },
                        ),
                    )
                }
            }
        }

        // The source no longer lists these, so their queued downloads could only fail
        removedChapters.mapNotNull { downloadManager.getQueuedDownloadOrNull(it.id) }
            .takeIf { it.isNotEmpty() }
            ?.let { downloadManager.cancelQueuedDownloads(it) }

        // Return if there's nothing to add, delete, or update to avoid unnecessary db transactions.
        if (newChapters.isEmpty() && removedUpdates.isEmpty() && updatedChapters.isEmpty()) {
            val isNextUpdateBeforeWindow = fetchWindow != null &&
                manga.nextUpdate.let { it == null || it < fetchWindow.start }
            if (manualFetch || manga.fetchInterval == 0 || isNextUpdateBeforeWindow) {
                updateManga.awaitUpdateFetchInterval(
                    manga,
                    timeZone,
                    now,
                    fetchWindow,
                )
            }
            return emptyList()
        }

        val changedOrDuplicateReadUrls = mutableSetOf<String>()

        val readChaptersByNumber = dbChapters.filter { it.read }.groupBy { it.number }
        val removedChaptersByNumber = removedChapters.groupBy { it.number }
        fun Chapter.removedDuplicates(): List<Chapter> {
            if (number == null) return emptyList()
            return removedChaptersByNumber[number].orEmpty().filter { it.isDuplicateOf(this) }
        }

        val markDuplicateAsRead = libraryPreferences.markDuplicateReadChapterAsRead.get()
            .contains(LibraryPreferences.MARK_DUPLICATE_CHAPTER_READ_NEW)

        // Date fetch is set in such a way that the upper ones will have bigger value than the lower ones
        // Sources MUST return the chapters from most to less recent, which is common.
        var itemCount = newChapters.size
        val toAdd = newChapters.map { toAddItem ->
            var chapter = toAddItem.copy(dateFetch = nowInstant + (itemCount--).milliseconds)

            val hasReadDuplicate = readChaptersByNumber[chapter.number]
                .orEmpty()
                .any { it.isDuplicateOf(chapter) }
            if (markDuplicateAsRead && hasReadDuplicate) {
                changedOrDuplicateReadUrls.add(chapter.url)
                chapter = chapter.copy(read = true)
            }

            val removedDuplicates = chapter.removedDuplicates()
            if (removedDuplicates.isEmpty()) return@map chapter

            chapter = chapter.copy(
                read = chapter.read || removedDuplicates.any { it.read },
                bookmark = removedDuplicates.any { it.bookmark },
                // Use the fetch date of the original entry to not pollute 'Updates' tab
                dateFetch = removedDuplicates.minOf { it.dateFetch },
            )

            changedOrDuplicateReadUrls.add(chapter.url)

            chapter
        }

        val added = chapterRepository.updateFromRemote(
            removed = removedUpdates,
            added = toAdd,
            updated = updatedChapters,
        )

        val excludedScanlators = getExcludedScanlators.await(manga.id).toHashSet()
        val includedLanguages = getIncludedLanguages.await(manga.id)
        fun Chapter.isExcluded() = contentAccess.isLockedAt(nowInstant) ||
            (scanlators.isNotEmpty() && scanlators.all { it in excludedScanlators }) ||
            (includedLanguages.isNotEmpty() && language != null && language !in includedLanguages)
        val openedReleases = openedChapters.filterNot { it.isExcluded() }

        // A first fetch lists the back catalogue, and chapters coming back under a deleted number were out already
        val foundRelease = dbChapters.isNotEmpty() &&
            toAdd.any { !it.isExcluded() && it.removedDuplicates().isEmpty() }

        // Set this manga as updated since chapters were changed
        // Note that last_update actually represents last time the chapter list changed at all
        updateManga.awaitUpdateFetchIntervalAndLastUpdate(
            manga = manga,
            timeZone = timeZone,
            dateTime = now,
            window = fetchWindow,
            foundRelease = foundRelease || openedReleases.isNotEmpty(),
        )

        return added.filterNot {
            it.url in changedOrDuplicateReadUrls || it.isExcluded()
        } + openedReleases
    }

    /**
     * Places chapters missing from [incoming] back near the unchanged chapters that followed them,
     * keeping their relative order even if the source reorders its list.
     */
    private fun mergeRemovedIntoSourceOrder(
        dbChapters: List<Chapter>,
        incoming: List<Chapter>,
        sourceUrls: Set<String>,
    ): List<Chapter> {
        val removedBeforeSurvivor = mutableMapOf<String, List<Chapter>>()
        var trailingRemoved = mutableListOf<Chapter>()
        var lastSurvivorUrl: String? = null

        for (chapter in dbChapters.sortedBy { it.sourceOrder }) {
            if (chapter.url !in sourceUrls) {
                trailingRemoved.add(chapter)
                continue
            }
            if (trailingRemoved.isNotEmpty()) {
                removedBeforeSurvivor[chapter.url] = trailingRemoved
                trailingRemoved = mutableListOf()
            }
            lastSurvivorUrl = chapter.url
        }

        if (removedBeforeSurvivor.isEmpty() && trailingRemoved.isEmpty()) return incoming

        return buildList(incoming.size + dbChapters.size) {
            for (chapter in incoming) {
                removedBeforeSurvivor[chapter.url]?.let(::addAll)
                add(chapter)
                if (chapter.url == lastSurvivorUrl) {
                    addAll(trailingRemoved)
                }
            }
            if (lastSurvivorUrl == null) {
                addAll(trailingRemoved)
            }
        }
    }
}
