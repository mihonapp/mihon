package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.chapter.model.copyFromSChapter
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.manga.interactor.GetExcludedScanlators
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
import tachiyomi.domain.chapter.model.NoChaptersException
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.isLocal
import java.lang.Long.max
import java.util.TreeSet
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
    private val libraryPreferences: LibraryPreferences,
    private val timeZoneContext: TimeZoneContext,
) {

    /**
     * Method to synchronize db chapters with source ones
     *
     * @param rawSourceChapters the chapters from the source.
     * @param manga the manga the chapters belong to.
     * @param source the source the manga belongs to.
     * @return Newly added chapters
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

        val timeZone = timeZoneContext.currentTimeZone()
        val nowInstant = Clock.System.now()
        val now = nowInstant.toLocalDateTime(timeZone)

        val sourceChapters = rawSourceChapters
            .distinctBy { it.url }
            .mapIndexed { i, sChapter ->
                Chapter.create()
                    .copyFromSChapter(sChapter)
                    .copy(name = with(ChapterSanitizer) { sChapter.name.sanitize(manga.title) })
                    .copy(
                        mangaId = manga.id,
                        sourceOrder = i.toLong(),
                        language = sChapter.language?.ifEmpty { null }?.lowercase() ?: manga.language,
                    )
            }

        val dbChapters = chapterRepository.getChapterByMangaId(manga.id)
        val dbChaptersByUrl = dbChapters.associateBy { it.url }

        val newChapters = mutableListOf<Chapter>()
        val updatedChapters = mutableListOf<ChapterRemoteUpdate>()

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
        val recognizedChapters = preparedChapters
            .zip(ChapterRecognition.parseChapterNumbers(manga.title, preparedChapters)) { chapter, numbering ->
                // Only "nan" is recognized; a null number or volume stays unnumbered
                chapter.copy(
                    volume = chapter.volume?.let { numbering.volume },
                    number = chapter.number?.let { numbering.chapter },
                )
            }

        val incoming = recognizedChapters.distinctBy { it.url }
        val sourceUrls = incoming.mapTo(mutableSetOf()) { it.url }
        val missing = dbChapters.filter { it.url !in sourceUrls }
        val replacements = matchChangedUrls(dbChapters, missing, incoming, dbChaptersByUrl)
        val replacedIds = replacements.values.mapTo(mutableSetOf()) { it.id }
        val removedChapters = missing.filterNot { it.id in replacedIds }

        for (chapter in incoming) {
            val dbChapter = dbChaptersByUrl[chapter.url] ?: replacements[chapter.url]

            if (dbChapter == null) {
                val toAddChapter = if (chapter.dateUpload == null) {
                    chapter.copy(dateUpload = maxSeenUploadDate ?: nowInstant)
                } else {
                    maxSeenUploadDate = listOfNotNull(maxSeenUploadDate, chapter.dateUpload).maxOrNull()
                    chapter
                }
                newChapters.add(toAddChapter)
            } else {
                if (shouldUpdateDbChapter.await(dbChapter, chapter)) {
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
                            url = chapter.url,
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
                        ),
                    )
                }
            }
        }

        // The source no longer lists these, so their queued downloads could only fail
        removedChapters.mapNotNull { downloadManager.getQueuedDownloadOrNull(it.id) }
            .takeIf { it.isNotEmpty() }
            ?.let { downloadManager.cancelQueuedDownloads(it) }

        if (newChapters.isEmpty() && removedChapters.isEmpty() && updatedChapters.isEmpty()) {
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

        val deletedChapterNumbers = TreeSet<Double>()
        val deletedReadChapterNumbers = TreeSet<Double>()
        val deletedBookmarkedChapterNumbers = TreeSet<Double>()

        val readChapterNumbers = dbChapters
            .asSequence()
            .filter { it.read && it.isRecognizedNumber }
            .map { it.chapterNumber }
            .toSet()

        removedChapters.forEach { chapter ->
            if (chapter.read) deletedReadChapterNumbers.add(chapter.chapterNumber)
            if (chapter.bookmark) deletedBookmarkedChapterNumbers.add(chapter.chapterNumber)
            deletedChapterNumbers.add(chapter.chapterNumber)
        }

        val deletedChapterNumberDateFetchMap = removedChapters.sortedByDescending { it.dateFetch }
            .associate { it.chapterNumber to it.dateFetch }

        val markDuplicateAsRead = libraryPreferences.markDuplicateReadChapterAsRead.get()
            .contains(LibraryPreferences.MARK_DUPLICATE_CHAPTER_READ_NEW)

        // Date fetch is set in such a way that the upper ones will have bigger value than the lower ones
        // Sources MUST return the chapters from most to less recent, which is common.
        var itemCount = newChapters.size
        val toAdd = newChapters.map { toAddItem ->
            var chapter = toAddItem.copy(dateFetch = nowInstant + (itemCount--).milliseconds)

            if (chapter.chapterNumber in readChapterNumbers && markDuplicateAsRead) {
                changedOrDuplicateReadUrls.add(chapter.url)
                chapter = chapter.copy(read = true)
            }

            if (!chapter.isRecognizedNumber || chapter.chapterNumber !in deletedChapterNumbers) return@map chapter

            chapter = chapter.copy(
                read = chapter.chapterNumber in deletedReadChapterNumbers,
                bookmark = chapter.chapterNumber in deletedBookmarkedChapterNumbers,
            )

            // Try to to use the fetch date of the original entry to not pollute 'Updates' tab
            deletedChapterNumberDateFetchMap[chapter.chapterNumber]?.let {
                chapter = chapter.copy(dateFetch = it)
            }

            changedOrDuplicateReadUrls.add(chapter.url)

            chapter
        }

        val added = chapterRepository.updateFromRemote(
            removedIds = removedChapters.map { it.id },
            added = toAdd,
            updated = updatedChapters,
        )

        val excludedScanlators = getExcludedScanlators.await(manga.id).toHashSet()
        fun Chapter.isExcluded() = scanlators.isNotEmpty() && scanlators.all { it in excludedScanlators }

        // A first fetch lists the back catalogue, and chapters coming back under a deleted number were out already
        val foundRelease = dbChapters.isNotEmpty() &&
            toAdd.any { chapter ->
                !chapter.isExcluded() &&
                    !(chapter.isRecognizedNumber && chapter.chapterNumber in deletedChapterNumbers)
            }

        // Set this manga as updated since chapters were changed
        // Note that last_update actually represents last time the chapter list changed at all
        updateManga.awaitUpdateFetchIntervalAndLastUpdate(manga, timeZone, now, fetchWindow, foundRelease)

        return added.filterNot { it.url in changedOrDuplicateReadUrls || it.isExcluded() }
    }

    private fun matchChangedUrls(
        dbChapters: List<Chapter>,
        missing: List<Chapter>,
        incoming: List<Chapter>,
        dbChaptersByUrl: Map<String, Chapter>,
    ): Map<String, Chapter> {
        if (missing.isEmpty()) return emptyMap()

        val unmatchedIncoming = incoming.filterNot { it.url in dbChaptersByUrl }
        if (unmatchedIncoming.isEmpty()) return emptyMap()

        val uniqueMissing = missing.uniqueByRelease()
        val uniqueIncoming = unmatchedIncoming.uniqueByRelease()
        val matches = uniqueIncoming.mapNotNull { (release, replacement) ->
            uniqueMissing[release]?.let { original -> original to replacement }
        }
        if (matches.isEmpty()) return emptyMap()

        return filterUnnumberedByPosition(matches, dbChapters, incoming, dbChaptersByUrl)
            .associate { (original, replacement) -> replacement.url to original }
    }

    // Unnumbered chapters can be matched if they're in the same position relative to unchanged URLs.
    private fun filterUnnumberedByPosition(
        matches: List<Pair<Chapter, Chapter>>,
        dbChapters: List<Chapter>,
        incoming: List<Chapter>,
        dbChaptersByUrl: Map<String, Chapter>,
    ): List<Pair<Chapter, Chapter>> {
        val unnumbered = matches.filterNot { (original, _) -> original.isRecognizedNumber }
        if (unnumbered.isEmpty()) return matches

        val anchors = incoming.mapNotNullTo(HashSet()) { chapter -> chapter.url.takeIf { it in dbChaptersByUrl } }
        if (anchors.isEmpty()) return matches

        val oldNeighbors = neighborAnchors(
            chapters = dbChapters.sortedBy { it.sourceOrder },
            anchors = anchors,
            targets = unnumbered.mapTo(HashSet()) { (original, _) -> original.url },
        )
        val newNeighbors = neighborAnchors(
            chapters = incoming,
            anchors = anchors,
            targets = unnumbered.mapTo(HashSet()) { (_, replacement) -> replacement.url },
        )
        return matches.filter { (original, replacement) ->
            original.isRecognizedNumber || oldNeighbors[original.url] == newNeighbors[replacement.url]
        }
    }

    private fun List<Chapter>.uniqueByRelease(): Map<Release, Chapter> =
        groupBy { it.release() }
            .mapNotNull { (release, chapters) -> chapters.singleOrNull()?.let { release to it } }
            .toMap()

    /** Finds the nearest unchanged chapter URL before and after each target URL. */
    private fun neighborAnchors(
        chapters: List<Chapter>,
        anchors: Set<String>,
        targets: Set<String>,
    ): Map<String, NeighborAnchors> {
        var anchorBefore: String? = null
        val waitingForAnchorAfter = mutableListOf<String>()
        val result = HashMap<String, NeighborAnchors>(targets.size)

        for (chapter in chapters) {
            if (chapter.url in anchors) {
                val anchorAfter = chapter.url
                for (url in waitingForAnchorAfter) {
                    result[url] = NeighborAnchors(before = anchorBefore, after = anchorAfter)
                }
                waitingForAnchorAfter.clear()
                anchorBefore = anchorAfter
            } else if (chapter.url in targets) {
                waitingForAnchorAfter.add(chapter.url)
            }
        }
        for (url in waitingForAnchorAfter) {
            result[url] = NeighborAnchors(before = anchorBefore, after = null)
        }
        return result
    }

    private fun Chapter.release() = Release(name, number, volume, scanlators, language)

    private data class NeighborAnchors(
        val before: String?,
        val after: String?,
    )

    private data class Release(
        val name: String,
        val number: String?,
        val volume: String?,
        val scanlators: List<String>,
        val language: String?,
    )
}
