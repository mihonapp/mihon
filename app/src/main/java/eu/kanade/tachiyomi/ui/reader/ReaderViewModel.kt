package eu.kanade.tachiyomi.ui.reader

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.manga.interactor.SetMangaReaderJoinFlags
import eu.kanade.domain.manga.interactor.SetMangaViewerFlags
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.chapterJoinMode
import eu.kanade.domain.manga.model.continuousChapterGapDp
import eu.kanade.domain.manga.model.continuousDownloadAheadCount
import eu.kanade.domain.manga.model.continuousDownloadAheadEnabled
import eu.kanade.domain.manga.model.continuousJoinBufferBack
import eu.kanade.domain.manga.model.continuousJoinBufferForward
import eu.kanade.domain.manga.model.readerOrientation
import eu.kanade.domain.manga.model.readingMode
import eu.kanade.domain.manga.model.withChapterJoinMode
import eu.kanade.domain.manga.model.withContinuousChapterGapDp
import eu.kanade.domain.manga.model.withContinuousDownloadAheadCount
import eu.kanade.domain.manga.model.withContinuousDownloadAheadEnabled
import eu.kanade.domain.manga.model.withContinuousJoinBufferBack
import eu.kanade.domain.manga.model.withContinuousJoinBufferForward
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.reader.ContinuousReadDebugLogger
import eu.kanade.tachiyomi.data.saver.Image
import eu.kanade.tachiyomi.data.saver.ImageSaver
import eu.kanade.tachiyomi.data.saver.Location
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.loader.ChapterLoader
import eu.kanade.tachiyomi.ui.reader.loader.DownloadPageLoader
import eu.kanade.tachiyomi.ui.reader.loader.HttpPageLoader
import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.util.chapter.filterDownloaded
import eu.kanade.tachiyomi.util.chapter.removeDuplicates
import eu.kanade.tachiyomi.util.editCover
import eu.kanade.tachiyomi.util.lang.byteSize
import eu.kanade.tachiyomi.util.storage.DiskUtil
import eu.kanade.tachiyomi.util.storage.cacheImageDir
import eu.kanade.tachiyomi.util.system.activeNetworkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.data.cache.ChapterCache
import tachiyomi.core.common.preference.toggle
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.isLocal
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Presenter used by the activity to perform background operations.
 */
@AssistedInject
class ReaderViewModel(
    @Assisted private val savedState: SavedStateHandle,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val context: Context,
    private val sourceManager: SourceManager,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
    private val imageSaver: ImageSaver,
    val readerPreferences: ReaderPreferences,
    private val basePreferences: BasePreferences,
    private val downloadPreferences: DownloadPreferences,
    private val trackPreferences: TrackPreferences,
    private val trackChapter: TrackChapter,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val getNextChapters: GetNextChapters,
    private val upsertHistory: UpsertHistory,
    private val updateChapter: UpdateChapter,
    private val setMangaViewerFlags: SetMangaViewerFlags,
    private val setMangaReaderJoinFlags: SetMangaReaderJoinFlags,
    private val getIncognitoState: GetIncognitoState,
    private val libraryPreferences: LibraryPreferences,
    private val coverManager: LocalCoverManager,
    private val updateManga: UpdateManga,
    private val coverCache: CoverCache,
    private val chapterCache: ChapterCache,
    private val downloadCache: DownloadCache,
    private val continuousReadDebugLogger: ContinuousReadDebugLogger,
) : ViewModel() {

    @AssistedFactory
    @ViewModelAssistedFactoryKey(ReaderViewModel::class)
    @ContributesIntoMap(AppScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): ReaderViewModel {
            return create(extras.createSavedStateHandle())
        }

        fun create(@Assisted savedState: SavedStateHandle): ReaderViewModel
    }

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    /**
     * Ids of the manga and chapter the reader was launched with, taken from the activity intent.
     */
    val mangaId = savedState.get<Long>("manga") ?: -1L
    private val initialChapterId = savedState.get<Long>("chapter") ?: -1L

    val hasValidArgs = mangaId != -1L && initialChapterId != -1L

    private val eventChannel = Channel<Event>()
    val eventFlow = eventChannel.receiveAsFlow()

    /**
     * The manga loaded in the reader. It can be null when instantiated for a short time.
     */
    val manga: Manga?
        get() = state.value.manga

    /**
     * The source of the manga loaded in the reader. Null until it has been resolved.
     */
    val source: Source?
        get() = state.value.source

    /**
     * The chapter id of the currently loaded chapter. Used to restore from process kill.
     */
    private var chapterId = savedState.get<Long>("chapter_id") ?: -1L
        set(value) {
            savedState["chapter_id"] = value
            field = value
        }

    /**
     * The visible page index of the currently loaded chapter. Used to restore from process kill.
     */
    private var chapterPageIndex = savedState.get<Int>("page_index") ?: -1
        set(value) {
            savedState["page_index"] = value
            field = value
        }

    /**
     * The chapter loader for the loaded manga. It'll be null until [manga] is set.
     */
    private var loader: ChapterLoader? = null

    /** The chapter of the page last selected, the only one that loads ahead. */
    @Volatile
    private var activeChapter: ReaderChapter? = null

    /**
     * The time the chapter was started reading
     */
    private var chapterReadStartTime: Instant? = null

    // Serializes the progress writes, which outlive the reader, so they are applied in order
    private val progressWrites = Mutex()

    private val deferredDeleteMutex = Mutex()
    private val deferredDeleteChapters = mutableMapOf<Long, Chapter>()

    private var continuousJoinBufferJob: Job? = null

    private val continuousJoinBufferMutex = Mutex()

    @Volatile
    private var continuousJoinBufferExpanding = false

    @Volatile
    private var lastContinuousJoinScrollMs = 0L

    // Scroll events caused by our own strip rebuild. Only the newest rebuild may release them.
    private var continuousJoinScrollEpoch = 0

    private var continuousJoinScrollEpochReleased = 0

    private var pendingContinuousJoinViewport: ContinuousJoinViewport? = null

    private val continuousJoinDisplayedChapterIds = mutableSetOf<Long>()

    // Set on Main, flushed from the chapter load too
    @Volatile
    private var pendingProgressChapter: ReaderChapter? = null
    private var pendingProgressSave: Job? = null

    private var chapterToDownload: Download? = null

    private var unfilteredChapterList: List<Chapter>? = null

    private suspend fun getUnfilteredChapterList(): List<Chapter> {
        return unfilteredChapterList
            ?: getChaptersByMangaId.await(manga!!.id, applyScanlatorFilter = false)
                .also { unfilteredChapterList = it }
    }

    /**
     * Chapter list for the active manga. Loaded by [init].
     */
    private lateinit var chapterList: List<ReaderChapter>

    private suspend fun loadChapterList(): List<ReaderChapter> {
        val manga = manga!!
        val chapters = getChaptersByMangaId.await(manga.id, applyScanlatorFilter = true)
            .let { filtered ->
                if (filtered.any { it.id == chapterId }) {
                    filtered
                } else {
                    filtered + getUnfilteredChapterList().filter { it.id == chapterId }
                }
            }

        val selectedChapter = chapters.find { it.id == chapterId }
            ?: error("Requested chapter of id $chapterId not found in chapter list")

        val chaptersForReader = when {
            (readerPreferences.skipRead.get() || readerPreferences.skipFiltered.get()) -> {
                val filteredChapters = chapters.filterNot {
                    when {
                        readerPreferences.skipRead.get() && it.read -> true
                        readerPreferences.skipFiltered.get() -> {
                            (manga.unreadFilterRaw == Manga.CHAPTER_SHOW_READ && !it.read) ||
                                (manga.unreadFilterRaw == Manga.CHAPTER_SHOW_UNREAD && it.read) ||
                                (
                                    manga.downloadedFilterRaw == Manga.CHAPTER_SHOW_DOWNLOADED &&
                                        !downloadManager.isChapterDownloaded(
                                            it.name,
                                            it.scanlator,
                                            it.url,
                                            manga.title,
                                            manga.source,
                                        )
                                    ) ||
                                (
                                    manga.downloadedFilterRaw == Manga.CHAPTER_SHOW_NOT_DOWNLOADED &&
                                        downloadManager.isChapterDownloaded(
                                            it.name,
                                            it.scanlator,
                                            it.url,
                                            manga.title,
                                            manga.source,
                                        )
                                    ) ||
                                (manga.bookmarkedFilterRaw == Manga.CHAPTER_SHOW_BOOKMARKED && !it.bookmark) ||
                                (manga.bookmarkedFilterRaw == Manga.CHAPTER_SHOW_NOT_BOOKMARKED && it.bookmark)
                        }
                        else -> false
                    }
                }

                if (filteredChapters.any { it.id == chapterId }) {
                    filteredChapters
                } else {
                    filteredChapters + listOf(selectedChapter)
                }
            }
            else -> chapters
        }

        return chaptersForReader
            .sortedWith(getChapterSort(manga, sortDescending = false))
            .run {
                if (readerPreferences.skipDupe.get()) {
                    removeDuplicates(selectedChapter)
                } else {
                    this
                }
            }
            .run {
                if (basePreferences.downloadedOnly.get()) {
                    filterDownloaded(manga, downloadCache)
                } else {
                    this
                }
            }
            .map(::ReaderChapter)
    }

    private var incognitoMode: Boolean = false
    private val downloadAheadAmount = downloadPreferences.autoDownloadWhileReading.get()

    init {
        // To save state
        state.map { it.viewerChapters?.currChapter }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach { currentChapter ->
                if (chapterPageIndex >= 0) {
                    // Restore from SavedState
                    currentChapter.requestedPage = chapterPageIndex
                } else if (!currentChapter.chapter.read) {
                    currentChapter.requestedPage = currentChapter.chapter.lastPageRead
                }
                chapterId = currentChapter.chapter.id
            }
            .launchIn(viewModelScope)

        if (hasValidArgs) {
            viewModelScope.launch { init() }
        }
    }

    override fun onCleared() {
        val currentChapters = state.value.viewerChapters
        if (currentChapters != null) {
            currentChapters.unref()
            chapterToDownload?.let {
                // viewModelScope is already cancelled here
                appScope.launch { downloadManager.addDownloadsToStartOfQueue(listOf(it)) }
            }
        }
    }

    /**
     * Called when the user pressed the back button and is going to leave the reader. Used to
     * trigger deletion of the downloaded chapters.
     */
    fun onActivityFinish() {
        flushContinuousJoinReadMarks()
        deletePendingChapters()
    }

    /**
     * Initializes this presenter with the [mangaId] and [initialChapterId] the reader was launched
     * with. This method will fetch the manga from the database and initialize the initial chapter.
     * Failures are reported through [State.initError].
     */
    private suspend fun init() {
        withContext(Dispatchers.IO) {
            continuousJoinDisplayedChapterIds.clear()
            try {
                val manga = getManga.await(mangaId) ?: error("Requested manga of id $mangaId not found")
                val source = sourceManager.getOrStub(manga.source)
                incognitoMode = getIncognitoState.await(manga.source)
                mutableState.update { it.copy(manga = manga, source = source) }
                if (chapterId == -1L) chapterId = initialChapterId

                loader = ChapterLoader(
                    context,
                    downloadManager,
                    downloadProvider,
                    chapterCache,
                    appScope,
                    ::canLoadAhead,
                    { it === activeChapter },
                    manga,
                    source,
                )

                chapterList = loadChapterList()
                loadChapter(loader!!, chapterList.first { chapterId == it.chapter.id })
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                mutableState.update { it.copy(initError = e) }
            }
        }
    }

    /**
     * Loads the given [chapter] with this [loader] and updates the currently active chapters.
     * Callers must handle errors.
     */
    @IgnorableReturnValue
    private suspend fun loadChapter(
        loader: ChapterLoader,
        chapter: ReaderChapter,
    ): ViewerChapters {
        loader.loadChapter(chapter)

        val chapterPos = chapterList.indexOf(chapter)
        val joinedChapters = if (isChapterJoinContinuous()) {
            joinedChaptersFor(chapter)
        } else {
            emptyList()
        }
        val newChapters = ViewerChapters(
            chapter,
            chapterList.getOrNull(chapterPos - 1),
            chapterList.getOrNull(chapterPos + 1),
            joinedChapters = joinedChapters,
        )
        debugLog(
            "load_chapter",
            "centerCh=${chapter.chapter.id} #${chapter.chapter.chapterNumber} joined=" +
                joinedChapters.joinToString { "${it.chapter.chapterNumber}" },
        )
        preloadNextChapterAfter(newChapters)
        if (joinedChapters.isNotEmpty()) {
            preloadJoinedBuffer(loader, chapter, joinedChapters)
        }

        withContext(Dispatchers.Main) {
            val toDownload = cancelQueuedDownloads(newChapters.currChapter)
            mutableState.update {
                // Add new references first to avoid unnecessary recycling
                newChapters.ref()
                it.viewerChapters?.unref()

                chapterToDownload = toDownload
                val previousDisplayed = it.displayedChapter
                val keepDisplayed = previousDisplayed != null &&
                    joinedChapters.any { joined -> joined.chapter.id == previousDisplayed.chapter.id }
                it.copy(
                    viewerChapters = newChapters,
                    bookmarked = newChapters.currChapter.chapter.bookmark,
                    displayedChapter = if (keepDisplayed) previousDisplayed else null,
                )
            }
        }
        return newChapters
    }

    fun isChapterJoinContinuous(): Boolean {
        return manga?.chapterJoinMode() == ReaderPreferences.ChapterJoinMode.CONTINUOUS
    }

    fun updateMangaReaderJoin(transform: (viewerFlags: Long) -> Long) {
        val mangaId = manga?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            setMangaReaderJoinFlags.awaitUpdate(mangaId, transform)
            val updatedManga = getManga.await(mangaId) ?: return@launch
            mutableState.update { it.copy(manga = updatedManga) }
            eventChannel.trySend(Event.ReloadViewerChapters)
        }
    }

    fun setChapterJoinMode(mode: ReaderPreferences.ChapterJoinMode) {
        updateMangaReaderJoin { it.withChapterJoinMode(mode) }
    }

    fun setContinuousChapterGapDp(gapDp: Int) {
        updateMangaReaderJoin { it.withContinuousChapterGapDp(gapDp) }
    }

    fun setContinuousJoinBufferBack(chapters: Int) {
        updateMangaReaderJoin { it.withContinuousJoinBufferBack(chapters) }
    }

    fun setContinuousJoinBufferForward(chapters: Int) {
        updateMangaReaderJoin { it.withContinuousJoinBufferForward(chapters) }
    }

    fun setContinuousDownloadAheadEnabled(enabled: Boolean) {
        val mangaId = manga?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            setMangaReaderJoinFlags.awaitUpdate(mangaId) { it.withContinuousDownloadAheadEnabled(enabled) }
            val updatedManga = getManga.await(mangaId) ?: return@launch
            mutableState.update { it.copy(manga = updatedManga) }
            eventChannel.trySend(Event.ReloadViewerChapters)
            if (enabled) {
                downloadContinuousAheadChaptersNow(updatedManga)
            }
        }
    }

    fun setContinuousDownloadAheadCount(chapters: Int) {
        val mangaId = manga?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            setMangaReaderJoinFlags.awaitUpdate(mangaId) { it.withContinuousDownloadAheadCount(chapters) }
            val updatedManga = getManga.await(mangaId) ?: return@launch
            mutableState.update { it.copy(manga = updatedManga) }
            eventChannel.trySend(Event.ReloadViewerChapters)
            if (updatedManga.continuousDownloadAheadEnabled()) {
                downloadContinuousAheadChaptersNow(updatedManga)
            }
        }
    }

    fun downloadContinuousAheadChapters() {
        val manga = manga ?: return
        viewModelScope.launch(Dispatchers.IO) {
            downloadContinuousAheadChaptersNow(manga)
        }
    }

    private suspend fun downloadContinuousAheadChaptersNow(manga: tachiyomi.domain.manga.model.Manga) {
        if (!manga.continuousDownloadAheadEnabled()) return
        if (!canLoadAhead()) return
        val amount = manga.continuousDownloadAheadCount()
        val currentChapter = getCurrentChapter() ?: return
        val position = chapterList.indexOf(currentChapter)
        if (position == -1) return
        val chaptersToDownload = chapterList.drop(position).take(amount).map { it.chapter }
        downloadManager.downloadChapters(manga, chaptersToDownload)
    }

    private fun isInJoinedViewerWindow(chapter: ReaderChapter): Boolean {
        val viewerChapters = state.value.viewerChapters ?: return false
        val joined = viewerChapters.joinedChapters
        if (joined.isNotEmpty()) {
            return joined.any { it.chapter.id == chapter.chapter.id }
        }
        return chapter == viewerChapters.currChapter ||
            chapter == viewerChapters.prevChapter ||
            chapter == viewerChapters.nextChapter
    }

    private var expandViewerWindowJob: Job? = null

    fun suppressContinuousJoinScroll(): Int {
        continuousJoinScrollEpoch += 1
        return continuousJoinScrollEpoch
    }

    fun releaseContinuousJoinScroll(epoch: Int) {
        if (epoch == continuousJoinScrollEpoch) {
            continuousJoinScrollEpochReleased = epoch
        }
    }

    fun isContinuousJoinScrollSuppressed(): Boolean {
        return continuousJoinScrollEpoch != continuousJoinScrollEpochReleased
    }

    fun onContinuousJoinScrollActive() {
        if (isContinuousJoinScrollSuppressed()) return
        lastContinuousJoinScrollMs = System.currentTimeMillis()
        if (!continuousJoinBufferExpanding) {
            continuousJoinBufferJob?.cancel()
        }
    }

    fun onContinuousJoinScroll(
        firstVisible: Int,
        lastVisible: Int,
        items: List<Any>,
    ) {
        if (isContinuousJoinScrollSuppressed()) return
        if (!isChapterJoinContinuous()) return
        if (state.value.viewerChapters?.joinedChapters.orEmpty().size <= 1) return
        if (firstVisible < 0) return

        val lastIndex = lastVisible.coerceAtLeast(firstVisible)
        applyContinuousJoinReadProgress(firstVisible, lastIndex, items)

        val viewport = continuousJoinViewport(firstVisible, lastIndex, items) ?: return
        updateContinuousJoinCurrentChapter(viewport.topPage.chapter)

        val joined = state.value.viewerChapters?.joinedChapters ?: return
        if (needsJoinBufferExpand(firstVisible, lastIndex, items, joined, viewport)) {
            requestContinuousJoinBufferExpand(viewport, firstVisible, lastIndex, items)
        }
    }

    fun onContinuousJoinScrollIdle(
        firstVisible: Int,
        lastVisible: Int,
        itemCount: Int,
        items: List<Any>,
    ) {
        if (isContinuousJoinScrollSuppressed()) return
        if (!isChapterJoinContinuous()) return
        if (state.value.viewerChapters?.joinedChapters.orEmpty().size <= 1) return
        if (firstVisible < 0 || itemCount == 0) return
        if (continuousJoinBufferExpanding) return

        val settledMs = System.currentTimeMillis() - lastContinuousJoinScrollMs
        if (settledMs < 200) return

        val lastIndex = lastVisible.coerceAtLeast(firstVisible)
        val viewport = continuousJoinViewport(firstVisible, lastIndex, items) ?: return
        val joined = state.value.viewerChapters?.joinedChapters ?: return
        if (!needsJoinBufferExpand(firstVisible, lastIndex, items, joined, viewport)) return
        requestContinuousJoinBufferExpand(viewport, firstVisible, lastIndex, items)
    }

    private data class ContinuousJoinViewport(
        val topPage: ReaderPage,
        val bottomPage: ReaderPage,
    )

    private fun continuousJoinViewport(
        firstVisible: Int,
        lastVisible: Int,
        items: List<Any>,
    ): ContinuousJoinViewport? {
        val topPage = ContinuousJoinScroll.readerPageAtOrAfter(items, firstVisible) ?: return null
        val bottomPage = ContinuousJoinScroll.readerPageAtOrBefore(items, lastVisible) ?: return null
        return ContinuousJoinViewport(topPage, bottomPage)
    }

    private fun continuousJoinBufferSettings(): Pair<Int, Int> {
        val manga = state.value.manga
        val back = manga?.continuousJoinBufferBack() ?: ReaderPreferences.CONTINUOUS_JOIN_BUFFER_BACK_DEFAULT
        val forward = manga?.continuousJoinBufferForward() ?: ReaderPreferences.CONTINUOUS_JOIN_BUFFER_FORWARD_DEFAULT
        return back to forward
    }

    private fun desiredJoinBuffer(topChapter: ReaderChapter, bottomChapter: ReaderChapter): List<ReaderChapter> {
        val (back, forward) = continuousJoinBufferSettings()
        return ContinuousJoinScroll.renderBuffer(chapterList, topChapter, bottomChapter, back, forward)
    }

    private fun needsJoinBufferExpand(
        firstVisible: Int,
        lastVisible: Int,
        items: List<Any>,
        joined: List<ReaderChapter>,
        viewport: ContinuousJoinViewport,
    ): Boolean {
        val desired = desiredJoinBuffer(viewport.topPage.chapter, viewport.bottomPage.chapter)
        if (ContinuousJoinScroll.bufferCovers(chapterList, joined, desired)) {
            return false
        }
        val (atStripStart, atStripEnd) = stripEdgeTouches(firstVisible, lastVisible, items, joined)
        return ContinuousJoinScroll.nextExpandStep(
            chapterList = chapterList,
            currentJoined = joined,
            desiredJoined = desired,
            atStripStart = atStripStart,
            atStripEnd = atStripEnd,
        ) != null
    }

    private fun stripEdgeTouches(
        firstVisible: Int,
        lastVisible: Int,
        items: List<Any>,
        joined: List<ReaderChapter>,
    ): Pair<Boolean, Boolean> {
        val firstStripPos = ContinuousJoinScroll.edgePagePosition(joined.first(), firstPage = true, items)
        val lastStripPos = ContinuousJoinScroll.edgePagePosition(joined.last(), firstPage = false, items)
        if (firstStripPos == -1 || lastStripPos == -1) {
            return true to true
        }
        val atStripStart = firstVisible <= firstStripPos + 1
        val atStripEnd = lastVisible >= lastStripPos - 1
        return atStripStart to atStripEnd
    }

    private fun requestContinuousJoinBufferExpand(
        viewport: ContinuousJoinViewport,
        firstVisible: Int,
        lastVisible: Int,
        items: List<Any>,
    ) {
        if (continuousJoinBufferExpanding) return
        pendingContinuousJoinViewport = viewport
        continuousJoinBufferJob?.cancel()
        continuousJoinBufferJob = viewModelScope.launch {
            delay(80)
            val pending = pendingContinuousJoinViewport ?: return@launch
            pendingContinuousJoinViewport = null
            applyContinuousJoinBufferExpand(pending, firstVisible, lastVisible, items)
        }
    }

    private suspend fun applyContinuousJoinBufferExpand(
        viewport: ContinuousJoinViewport,
        firstVisible: Int,
        lastVisible: Int,
        items: List<Any>,
    ) {
        continuousJoinBufferMutex.withLock {
            if (continuousJoinBufferExpanding) return@withLock
            val viewerChapters = state.value.viewerChapters ?: return@withLock
            val joined = viewerChapters.joinedChapters
            if (joined.size <= 1) return@withLock

            val desired = desiredJoinBuffer(viewport.topPage.chapter, viewport.bottomPage.chapter)
            val (atStripStart, atStripEnd) = stripEdgeTouches(firstVisible, lastVisible, items, joined)
            val expandStep = ContinuousJoinScroll.nextExpandStep(
                chapterList = chapterList,
                currentJoined = joined,
                desiredJoined = desired,
                atStripStart = atStripStart,
                atStripEnd = atStripEnd,
            ) ?: return@withLock

            val chapterLoader = loader ?: return@withLock
            continuousJoinBufferExpanding = true
            try {
                val awaitingPages = expandStep.chapters.filter { chapter ->
                    chapter.state !is ReaderChapter.State.Loaded
                }
                val loadingEarlier = awaitingPages.firstOrNull {
                    chapterList.indexOf(it) < chapterList.indexOf(joined.first())
                }
                val loadingLater = awaitingPages.lastOrNull {
                    chapterList.indexOf(it) > chapterList.indexOf(joined.last())
                }
                if (loadingEarlier != null || loadingLater != null) {
                    withContext(Dispatchers.Main) {
                        mutableState.update {
                            it.copy(
                                continuousJoinLoadingEarlier = loadingEarlier,
                                continuousJoinLoadingLater = loadingLater,
                            )
                        }
                        eventChannel.trySend(Event.ReloadViewerChapters)
                    }
                }

                for (chapter in expandStep.chapters) {
                    preloadChapterIfNeeded(chapterLoader, chapter)
                }

                val newJoined = expandStep.joined
                val topChapter = viewport.topPage.chapter
                val bottomChapter = viewport.bottomPage.chapter
                val topPos = chapterList.indexOf(topChapter)
                val bottomPos = chapterList.indexOf(bottomChapter)
                if (topPos == -1 || bottomPos == -1) return@withLock

                val newViewerChapters = ViewerChapters(
                    topChapter,
                    chapterList.getOrNull(topPos - 1),
                    chapterList.getOrNull(bottomPos + 1),
                    joinedChapters = newJoined,
                )

                val addedNumbers = expandStep.chapters.joinToString { it.chapter.chapterNumber.toString() }
                debugLog(
                    "join_buffer",
                    "step=${expandStep.direction.name} added=$addedNumbers " +
                        "viewportTop=${topChapter.chapter.chapterNumber} " +
                        "viewportBottom=${bottomChapter.chapter.chapterNumber} " +
                        "joined=${newJoined.joinToString { it.chapter.chapterNumber.toString() }}",
                )

                withContext(Dispatchers.Main) {
                    mutableState.update {
                        newViewerChapters.ref()
                        it.viewerChapters?.unref()
                        it.copy(
                            viewerChapters = newViewerChapters,
                            displayedChapter = it.displayedChapter,
                            continuousJoinLoadingEarlier = null,
                            continuousJoinLoadingLater = null,
                        )
                    }
                    eventChannel.trySend(Event.ReloadViewerChapters)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                withContext(Dispatchers.Main) {
                    mutableState.update {
                        it.copy(
                            continuousJoinLoadingEarlier = null,
                            continuousJoinLoadingLater = null,
                        )
                    }
                    eventChannel.trySend(Event.ReloadViewerChapters)
                }
            } finally {
                continuousJoinBufferExpanding = false
            }
        }
    }

    private fun updateContinuousJoinCurrentChapter(topChapter: ReaderChapter) {
        mutableState.update { readerState ->
            val windowChapter = readerState.viewerChapters?.currChapter
            val displayed = if (topChapter === windowChapter) null else topChapter
            if (readerState.displayedChapter == displayed && chapterId == topChapter.chapter.id) {
                return@update readerState
            }
            chapterId = topChapter.chapter.id
            readerState.copy(displayedChapter = displayed)
        }
    }

    private fun applyContinuousJoinReadProgress(firstVisible: Int, lastVisible: Int, items: List<Any>) {
        for (position in firstVisible..lastVisible) {
            val page = items.getOrNull(position) as? ReaderPage ?: continue
            updateVisiblePageProgress(page)
        }
    }

    private fun flushContinuousJoinReadMarks() {
        if (!isChapterJoinContinuous()) return
        if (incognitoMode) return
        for (readerChapter in chapterList) {
            if (readerChapter.chapter.id !in continuousJoinDisplayedChapterIds) continue
            if (readerChapter.chapter.read) continue
            val pages = readerChapter.pages ?: continue
            if (pages.isEmpty()) continue
            val lastSeen = readerChapter.chapter.lastPageRead
            if (lastSeen < pages.lastIndex) continue
            completeChapterAsRead(readerChapter)
        }
    }

    private fun updateVisiblePageProgress(page: ReaderPage) {
        val readerChapter = page.chapter
        val pageIndex = page.index
        if (incognitoMode || page.status is Page.State.Error) return

        continuousJoinDisplayedChapterIds.add(readerChapter.chapter.id)

        mutableState.update {
            it.copy(currentPage = pageIndex + 1)
        }
        readerChapter.requestedPage = pageIndex
        chapterPageIndex = pageIndex

        val newLastPageRead = maxOf(readerChapter.chapter.lastPageRead, pageIndex)
        if (pendingProgressChapter != readerChapter) saveChapterProgress()
        readerChapter.update { chapter ->
            chapter.copy(lastPageRead = newLastPageRead, read = chapter.read)
        }
        pendingProgressSave?.cancel()
        pendingProgressChapter = readerChapter
        pendingProgressSave = viewModelScope.launch {
            delay(PROGRESS_SAVE_DELAY)
            saveChapterProgress()
        }

        val pages = readerChapter.pages ?: return
        val inJoinedContinuous =
            isChapterJoinContinuous() && state.value.viewerChapters?.joinedChapters.orEmpty().size > 1
        val isLastInManga = chapterList.indexOf(readerChapter) == chapterList.lastIndex
        if (
            !inJoinedContinuous &&
            isLastInManga &&
            pageIndex == pages.lastIndex &&
            !readerChapter.chapter.read
        ) {
            pendingProgressChapter = null
            writeChapterProgress(readerChapter, onComplete = true)
        }
    }

    private fun maybeExpandViewerWindow(chapter: ReaderChapter, page: ReaderPage) {
        if (isChapterJoinContinuous() && state.value.viewerChapters?.joinedChapters?.isNotEmpty() == true) {
            return
        }
        val viewerChapters = state.value.viewerChapters ?: return
        val pages = chapter.pages ?: return
        val nearStart = page.number <= 2
        val nearEnd = page.number >= pages.lastIndex - 2
        val shouldExpand = when (chapter) {
            viewerChapters.prevChapter -> nearStart
            viewerChapters.nextChapter -> nearEnd
            else -> false
        }
        if (shouldExpand) {
            scheduleExpandViewerWindow(chapter)
        }
    }

    private fun scheduleExpandViewerWindow(recenterChapter: ReaderChapter) {
        expandViewerWindowJob?.cancel()
        expandViewerWindowJob = viewModelScope.launch {
            delay(EXPAND_VIEWER_WINDOW_DEBOUNCE_MS)
            loadNewChapter(recenterChapter)
        }
    }

    private fun joinedChaptersFor(openingChapter: ReaderChapter): List<ReaderChapter> {
        val (back, forward) = continuousJoinBufferSettings()
        return ContinuousJoinScroll.renderBuffer(chapterList, openingChapter, openingChapter, back, forward)
    }

    private suspend fun preloadChapterIfNeeded(loader: ChapterLoader, chapter: ReaderChapter): Boolean {
        if (chapter.state is ReaderChapter.State.Loaded) return false
        if (chapter.state is ReaderChapter.State.Loading) return false
        return try {
            loader.loadChapter(chapter)
            true
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            false
        }
    }

    private fun preloadJoinedBuffer(
        loader: ChapterLoader,
        centerChapter: ReaderChapter,
        joined: List<ReaderChapter>,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            var reloaded = false
            for (chapter in joined) {
                if (chapter === centerChapter) continue
                if (chapter.state is ReaderChapter.State.Loaded) continue
                if (chapter.state is ReaderChapter.State.Loading) continue
                try {
                    loader.loadChapter(chapter)
                    reloaded = true
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                }
            }
            if (reloaded) {
                eventChannel.trySend(Event.ReloadViewerChapters)
            }
        }
    }

    /**
     * Called when the user changed to the given [chapter] when changing pages from the viewer.
     * It's used only to set this chapter as active.
     */
    private fun loadNewChapter(chapter: ReaderChapter) {
        val loader = loader ?: return

        viewModelScope.launch(Dispatchers.IO) {
            logcat { "Loading ${chapter.chapter.url}" }

            updateHistory()
            restartReadTimer()

            try {
                loadChapter(loader, chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                logcat(LogPriority.ERROR, e)
            }
        }
    }

    /**
     * Called when the user is going to load the prev/next chapter through the toolbar buttons.
     */
    private suspend fun loadAdjacent(chapter: ReaderChapter) {
        val loader = loader ?: return

        logcat { "Loading adjacent ${chapter.chapter.url}" }

        mutableState.update { it.copy(isLoadingAdjacentChapter = true) }
        try {
            withContext(Dispatchers.IO) {
                loadChapter(loader, chapter)
            }
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            logcat(LogPriority.ERROR, e)
        } finally {
            mutableState.update { it.copy(isLoadingAdjacentChapter = false) }
        }
    }

    private var nextChapterPreloadJob: Job? = null

    /**
     * Preloads the next chapter of [chapters] once the current one has loaded, so it doesn't take bandwidth from the
     * pages being read. Skipped when loading ahead isn't allowed on this network.
     */
    private fun preloadNextChapterAfter(chapters: ViewerChapters) {
        val nextChapter = chapters.nextChapter ?: return
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = viewModelScope.launch(Dispatchers.IO) {
            if (!canLoadAhead()) return@launch
            val current = chapters.currChapter
            // Only online pages load in the background; other loaders load a page once it's shown
            if (current.pageLoader is HttpPageLoader) {
                current.pages.orEmpty().forEach { page ->
                    page.statusFlow.first { it == Page.State.Ready || it is Page.State.Error }
                }
            }
            preload(nextChapter)
        }
    }

    /**
     * Whether online chapters may load past the pages near the one being read.
     */
    private fun canLoadAhead(): Boolean =
        !readerPreferences.loadAheadOnlyOverWifi.get() || context.activeNetworkState().isWifi

    /**
     * Called when the viewers decide it's a good time to preload a [chapter] and improve the UX so
     * that the user doesn't have to wait too long to continue reading.
     */
    suspend fun preload(chapter: ReaderChapter) {
        if (chapter.state is ReaderChapter.State.Loaded || chapter.state == ReaderChapter.State.Loading) {
            return
        }

        if (chapter.pageLoader?.isLocal == false) {
            val manga = manga ?: return
            val dbChapter = chapter.chapter
            val source = state.value.source ?: return
            val isDownloaded = downloadManager.isChapterDownloadedOnDisk(
                dbChapter.name,
                dbChapter.scanlator,
                dbChapter.url,
                manga.title,
                source,
            )
            if (isDownloaded) {
                chapter.state = ReaderChapter.State.Wait
            }
        }

        if (chapter.state != ReaderChapter.State.Wait && chapter.state !is ReaderChapter.State.Error) {
            return
        }

        val loader = loader ?: return
        try {
            logcat { "Preloading ${chapter.chapter.url}" }
            loader.loadChapter(chapter)
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            return
        }
        eventChannel.trySend(Event.ReloadViewerChapters)
    }

    /**
     * Called every time a page changes on the reader. Used to mark the flag of chapters being
     * read, update tracking services, enqueue downloaded chapter deletion, and updating the active chapter if this
     * [page]'s chapter is different from the currently active.
     */
    fun onPageSelected(page: ReaderPage) {
        // InsertPage doesn't change page progress
        if (page is InsertPage) {
            return
        }

        val selectedChapter = page.chapter
        val pages = selectedChapter.pages ?: return
        activeChapter = selectedChapter
        selectedChapter.pageLoader?.onPageSelected(page)

        debugLog(
            "page_selected",
            "mangaId=$mangaId ch=${selectedChapter.chapter.chapterNumber} id=${selectedChapter.chapter.id} " +
                "page=${page.number}/${pages.size} read=${selectedChapter.chapter.read}",
        )

        val inJoinedContinuous =
            isChapterJoinContinuous() && state.value.viewerChapters?.joinedChapters.orEmpty().size > 1
        if (inJoinedContinuous) {
            updateVisiblePageProgress(page)
        } else {
            updateChapterProgress(selectedChapter, page)
        }

        chapterId = selectedChapter.chapter.id
        if (isChapterJoinContinuous()) {
            if (isInJoinedViewerWindow(selectedChapter)) {
                val windowCenter = state.value.viewerChapters?.currChapter
                val displayed = if (selectedChapter === windowCenter) null else selectedChapter
                mutableState.update { it.copy(displayedChapter = displayed) }
                maybeExpandViewerWindow(selectedChapter, page)
            } else {
                logcat { "Setting ${selectedChapter.chapter.url} as active" }
                loadNewChapter(selectedChapter)
            }
        } else if (selectedChapter != getCurrentChapter()) {
            logcat { "Setting ${selectedChapter.chapter.url} as active" }
            loadNewChapter(selectedChapter)
        }

        val inDownloadRange = page.number.toDouble() / pages.size > 0.25
        if (inDownloadRange) {
            downloadNextChapters()
            if (isChapterJoinContinuous() && manga?.continuousDownloadAheadEnabled() == true) {
                val currentManga = manga
                if (currentManga != null) {
                    viewModelScope.launch(Dispatchers.IO) {
                        downloadContinuousAheadChaptersNow(currentManga)
                    }
                }
            }
        }

        eventChannel.trySend(Event.PageChanged)
    }

    private fun downloadNextChapters() {
        if (downloadAheadAmount == 0) return
        val manga = manga ?: return

        // Only download ahead if current + next chapter is already downloaded too to avoid jank
        if (getCurrentChapter()?.pageLoader !is DownloadPageLoader) return
        val nextChapter = state.value.viewerChapters?.nextChapter?.chapter ?: return

        viewModelScope.launch(Dispatchers.IO) {
            val isNextChapterDownloaded = downloadManager.isChapterDownloaded(
                nextChapter.name,
                nextChapter.scanlator,
                nextChapter.url,
                manga.title,
                manga.source,
            )
            if (!isNextChapterDownloaded) return@launch

            val chaptersToDownload = getNextChapters.await(manga.id, nextChapter.id).run {
                if (readerPreferences.skipDupe.get()) {
                    removeDuplicates(nextChapter)
                } else {
                    this
                }
            }.take(downloadAheadAmount)

            downloadManager.downloadChapters(
                manga,
                chaptersToDownload,
            )
        }
    }

    /**
     * Removes [currentChapter] from download queue
     * if setting is enabled and [currentChapter] is queued for download
     */
    private suspend fun cancelQueuedDownloads(currentChapter: ReaderChapter): Download? {
        return downloadManager.getQueuedDownloadOrNull(currentChapter.chapter.id)?.also {
            downloadManager.cancelQueuedDownloads(listOf(it))
        }
    }

    /**
     * Determines if deleting option is enabled and nth to last chapter actually exists.
     * If both conditions are satisfied enqueues chapter for delete
     * @param currentChapter current chapter, which is going to be marked as read.
     */
    private fun removeAfterReadSlotsForCurrentManga(): Int {
        val slots = downloadPreferences.removeAfterReadSlots.get()
        if (slots < 0) return slots
        if (!isChapterJoinContinuous()) return slots
        // Settings use 0 = last read, 1 = second before it, etc.; doubling the ordinal (e.g. 5th → 10th)
        return slots * 2 + 1
    }

    private suspend fun deleteChapterIfNeeded(currentChapter: ReaderChapter) {
        val removeAfterReadSlots = removeAfterReadSlotsForCurrentManga()
        if (removeAfterReadSlots == -1) return

        if (isChapterJoinContinuous()) {
            val joinIds = state.value.viewerChapters?.joinedChapters
                ?.map { it.chapter.id }
                .orEmpty()
            val chapterToMaybeDelete = chapterList.getOrNull(
                chapterList.indexOf(currentChapter) - removeAfterReadSlots,
            )
            if (chapterToMaybeDelete != null) {
                val id = chapterToMaybeDelete.chapter.id
                if (id in joinIds || id in continuousJoinDisplayedChapterIds) {
                    return
                }
            }
        }

        // Determine which chapter should be deleted and enqueue
        val currentChapterPosition = chapterList.indexOf(currentChapter)
        val chapterToDelete = chapterList.getOrNull(currentChapterPosition - removeAfterReadSlots)

        // If chapter is completely read, no need to download it
        chapterToDownload = null

        if (chapterToDelete == null || !chapterToDelete.chapter.read) return

        val markDuplicateAsRead = libraryPreferences.markDuplicateReadChapterAsRead.get()
            .contains(LibraryPreferences.MARK_DUPLICATE_CHAPTER_READ_EXISTING)
        val duplicateChapters = if (markDuplicateAsRead) {
            getUnfilteredChapterList()
                .filter {
                    it.id != chapterToDelete.chapter.id &&
                        it.isRecognizedNumber &&
                        it.chapterNumber == chapterToDelete.chapter.chapterNumber
                }
                // The list is loaded once, before these were marked read along with chapterToDelete
                .map { it.copy(read = true) }
        } else {
            emptyList()
        }
        val toStage = listOf(chapterToDelete.chapter) + duplicateChapters
        debugLog(
            "delete_stage",
            "after completing ch=${currentChapter.chapter.chapterNumber} " +
                "slots=$removeAfterReadSlots staged=${toStage.map { it.chapterNumber }}",
        )
        stageChaptersForDeleteAfterReader(toStage)
    }

    /**
     * Saves the chapter progress (last read page and whether it's read)
     * if incognito mode isn't on.
     *
     * Completing a chapter is saved right away. Other page changes are saved once the reader settles on a page, or
     * when [saveChapterProgress] is called, so flipping through pages doesn't write to the database on every page.
     */
    private fun updateChapterProgress(readerChapter: ReaderChapter, page: Page) {
        val pageIndex = page.index

        mutableState.update {
            it.copy(currentPage = pageIndex + 1)
        }
        readerChapter.requestedPage = pageIndex
        chapterPageIndex = pageIndex

        if (incognitoMode || page.status is Page.State.Error) return

        val joined = state.value.viewerChapters?.joinedChapters.orEmpty()
        val inContinuousJoin = isChapterJoinContinuous() && joined.size > 1
        val onLastPage = readerChapter.pages?.lastIndex == pageIndex
        val isLastInManga = chapterList.indexOf(readerChapter) == chapterList.lastIndex
        val read = when {
            readerChapter.chapter.read -> true
            inContinuousJoin && isLastInManga && onLastPage -> true
            inContinuousJoin -> false
            onLastPage -> true
            else -> false
        }
        val completeChapter = when {
            inContinuousJoin -> isLastInManga && onLastPage
            else -> onLastPage
        }
        // A page change in another chapter would replace that chapter's pending save
        if (pendingProgressChapter != readerChapter) saveChapterProgress()
        readerChapter.update { it.copy(lastPageRead = pageIndex, read = read) }
        pendingProgressSave?.cancel()

        if (completeChapter) {
            pendingProgressChapter = null
            writeChapterProgress(readerChapter, onComplete = true)
        } else {
            pendingProgressChapter = readerChapter
            pendingProgressSave = viewModelScope.launch {
                delay(PROGRESS_SAVE_DELAY)
                saveChapterProgress()
            }
        }
    }

    /**
     * Writes the progress of the chapter whose page change hasn't been saved yet.
     */
    private fun saveChapterProgress() {
        val readerChapter = pendingProgressChapter ?: return
        pendingProgressChapter = null
        writeChapterProgress(readerChapter, onComplete = false)
    }

    /**
     * Writes the progress of [readerChapter] on the app scope, so it's saved even when the reader is closing.
     */
    private fun writeChapterProgress(readerChapter: ReaderChapter, onComplete: Boolean) {
        // Immediate and through the mutex, which is fair, so the writes land in the order they were made
        appScope.launch(Dispatchers.Main.immediate) {
            progressWrites.withLock {
                if (onComplete) updateChapterProgressOnComplete(readerChapter)

                val chapter = readerChapter.chapter
                updateChapter.await(
                    ChapterUpdate(chapter.id) {
                        read = chapter.read
                        lastPageRead = chapter.lastPageRead
                    },
                )
            }
        }
    }

    private suspend fun updateChapterProgressOnComplete(readerChapter: ReaderChapter) {
        updateTrackChapterRead(readerChapter)
        deleteChapterIfNeeded(readerChapter)

        val markDuplicateAsRead = libraryPreferences.markDuplicateReadChapterAsRead.get()
            .contains(LibraryPreferences.MARK_DUPLICATE_CHAPTER_READ_EXISTING)
        if (!markDuplicateAsRead) return

        val duplicateUnreadChapters = getUnfilteredChapterList()
            .mapNotNull { chapter ->
                if (
                    !chapter.read &&
                    chapter.isRecognizedNumber &&
                    chapter.chapterNumber == readerChapter.chapter.chapterNumber
                ) {
                    ChapterUpdate(chapter.id) { read = true }
                } else {
                    null
                }
            }
        updateChapter.awaitAll(duplicateUnreadChapters)
    }

    fun restartReadTimer() {
        chapterReadStartTime = Clock.System.now()
    }

    /**
     * Saves the chapter last read history on the app scope, so it's written even when the reader is closing.
     */
    fun saveHistory() {
        // Immediate so the read time is taken when the reader pauses
        appScope.launch(Dispatchers.Main.immediate) { updateHistory() }
    }

    /**
     * Saves the chapter last read history if incognito mode isn't on.
     */
    private suspend fun updateHistory() {
        saveChapterProgress()
        getCurrentChapter()?.let { readerChapter ->
            if (incognitoMode) return@let

            val chapterId = readerChapter.chapter.id
            val endTime = Clock.System.now()
            val sessionReadDuration = chapterReadStartTime?.let { (endTime - it).inWholeMilliseconds } ?: 0
            chapterReadStartTime = null

            upsertHistory.await(HistoryUpdate(chapterId, endTime, sessionReadDuration))
        }
    }

    /**
     * Called from the activity to load and set the next chapter as active.
     */
    suspend fun loadNextChapter() {
        val nextChapter = state.value.viewerChapters?.nextChapter ?: return
        loadAdjacent(nextChapter)
    }

    /**
     * Called from the activity to load and set the previous chapter as active.
     */
    suspend fun loadPreviousChapter() {
        val prevChapter = state.value.viewerChapters?.prevChapter ?: return
        loadAdjacent(prevChapter)
    }

    /**
     * Returns the currently active chapter.
     */
    private fun getCurrentChapter(): ReaderChapter? {
        return state.value.currentChapter
    }

    fun getSource() = state.value.source as? HttpSource

    fun getChapterUrl(): String? {
        val sChapter = getCurrentChapter()?.chapter?.toSChapter() ?: return null
        val source = getSource() ?: return null

        return try {
            source.getChapterUrl(sChapter)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        }
    }

    /**
     * Bookmarks the currently active chapter.
     */
    fun toggleChapterBookmark() {
        val readerChapter = getCurrentChapter() ?: return
        val bookmarked = !readerChapter.chapter.bookmark
        readerChapter.update { it.copy(bookmark = bookmarked) }

        // On Main so quick toggles are saved in order
        viewModelScope.launch {
            updateChapter.await(
                ChapterUpdate(readerChapter.chapter.id) {
                    bookmark = bookmarked
                },
            )
        }

        mutableState.update {
            it.copy(
                bookmarked = bookmarked,
            )
        }
    }

    /**
     * Returns the viewer position used by this manga or the default one.
     */
    fun getMangaReadingMode(resolveDefault: Boolean = true): Int {
        val default = readerPreferences.defaultReadingMode.get()
        val readingMode = ReadingMode.fromPreference(manga?.readingMode?.toInt())
        return when {
            resolveDefault && readingMode == ReadingMode.DEFAULT -> default
            else -> manga?.readingMode?.toInt() ?: default
        }
    }

    private var readingModeJob: Job? = null

    /**
     * Updates the viewer position for the open manga.
     */
    fun setMangaReadingMode(readingMode: ReadingMode) {
        val manga = manga ?: return
        // Only the latest pick matters, and letting an older one finish last would restore its choice
        readingModeJob?.cancel()
        readingModeJob = viewModelScope.launch(Dispatchers.IO) {
            setMangaViewerFlags.awaitSetReadingMode(manga.id, readingMode.flagValue.toLong())
            val updatedManga = getManga.await(manga.id)
            val currChapters = state.value.viewerChapters
            if (currChapters != null) {
                // Save current page
                val currChapter = currChapters.currChapter
                currChapter.requestedPage = currChapter.chapter.lastPageRead

                mutableState.update { it.copy(manga = updatedManga) }
                eventChannel.send(Event.ReloadViewerChapters)
            }
        }
    }

    /**
     * Returns the orientation type used by this manga or the default one.
     */
    fun getMangaOrientation(resolveDefault: Boolean = true): Int {
        val default = readerPreferences.defaultOrientationType.get()
        val orientation = ReaderOrientation.fromPreference(manga?.readerOrientation?.toInt())
        return when {
            resolveDefault && orientation == ReaderOrientation.DEFAULT -> default
            else -> manga?.readerOrientation?.toInt() ?: default
        }
    }

    private var orientationJob: Job? = null

    /**
     * Updates the orientation type for the open manga.
     */
    fun setMangaOrientationType(orientation: ReaderOrientation) {
        val manga = manga ?: return
        // Only the latest pick matters, and letting an older one finish last would restore its choice
        orientationJob?.cancel()
        orientationJob = viewModelScope.launch(Dispatchers.IO) {
            setMangaViewerFlags.awaitSetOrientation(manga.id, orientation.flagValue.toLong())
            val updatedManga = getManga.await(manga.id)
            val currChapters = state.value.viewerChapters
            if (currChapters != null) {
                // Save current page
                val currChapter = currChapters.currChapter
                currChapter.requestedPage = currChapter.chapter.lastPageRead

                mutableState.update { it.copy(manga = updatedManga) }
                eventChannel.send(Event.SetOrientation(getMangaOrientation()))
                eventChannel.send(Event.ReloadViewerChapters)
            }
        }
    }

    fun reloadViewerChapters() {
        val chapter = state.value.currentChapter ?: state.value.viewerChapters?.currChapter ?: run {
            eventChannel.trySend(Event.ReloadViewerChapters)
            return
        }
        val loader = loader ?: run {
            eventChannel.trySend(Event.ReloadViewerChapters)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                loadChapter(loader, chapter)
                debugLog("reload_viewer", "rebuilt join around ch=${chapter.chapter.id}")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
                eventChannel.trySend(Event.ReloadViewerChapters)
            }
        }
    }

    fun logContinuousReadDebug(category: String, message: String) {
        debugLog(category, message)
    }

    private fun debugLog(category: String, message: String) {
        continuousReadDebugLogger.log(category, message)
    }

    private fun completeChapterAsRead(readerChapter: ReaderChapter) {
        val lastPageIndex = readerChapter.pages?.lastIndex ?: return
        if (readerChapter.chapter.read) return
        debugLog(
            "mark_read",
            "complete ch=${readerChapter.chapter.chapterNumber} id=${readerChapter.chapter.id}",
        )
        readerChapter.update { it.copy(read = true, lastPageRead = lastPageIndex) }
        writeChapterProgress(readerChapter, onComplete = true)
    }

    fun toggleCropBorders(): Boolean {
        val isPagerType = ReadingMode.isPagerType(getMangaReadingMode())
        return if (isPagerType) {
            readerPreferences.cropBorders.toggle()
        } else {
            readerPreferences.cropBordersWebtoon.toggle()
        }
    }

    /**
     * Generate a filename for the given [manga] and [page]
     */
    private fun generateFilename(
        manga: Manga,
        page: ReaderPage,
    ): String {
        val chapter = page.chapter.chapter
        val filenameSuffix = " - ${page.number}"
        return DiskUtil.buildValidFilename(
            "${manga.title} - ${chapter.name}",
            DiskUtil.MAX_FILE_NAME_BYTES - filenameSuffix.byteSize(),
        ) + filenameSuffix
    }

    fun showMenus(visible: Boolean) {
        mutableState.update { it.copy(menuVisible = visible) }
    }

    fun openReadingModeSelectDialog() {
        mutableState.update { it.copy(dialog = Dialog.ReadingModeSelect) }
    }

    fun openOrientationModeSelectDialog() {
        mutableState.update { it.copy(dialog = Dialog.OrientationModeSelect) }
    }

    fun openPageDialog(page: ReaderPage) {
        mutableState.update { it.copy(dialog = Dialog.PageActions(page)) }
    }

    fun openSettingsDialog() {
        mutableState.update { it.copy(dialog = Dialog.Settings) }
    }

    fun closeDialog() {
        mutableState.update { it.copy(dialog = null) }
    }

    /**
     * Saves the image of the selected page on the pictures directory and notifies the UI of the result.
     * There's also a notification to allow sharing the image somewhere else or deleting it.
     */
    fun saveImage() {
        val page = (state.value.dialog as? Dialog.PageActions)?.page
        if (page?.status != Page.State.Ready) return
        val manga = manga ?: return

        val notifier = SaveImageNotifier(context)
        notifier.onClear()

        val filename = generateFilename(manga, page)

        // Pictures directory.
        val relativePath = if (readerPreferences.folderPerManga.get()) {
            DiskUtil.buildValidFilename(
                manga.title,
            )
        } else {
            ""
        }

        // The save and its notification outlive the reader, the result event doesn't
        viewModelScope.launch {
            val result = appScope.async {
                try {
                    val uri = imageSaver.save(
                        image = Image.Page(
                            inputStream = page.stream!!,
                            name = filename,
                            location = Location.Pictures.create(relativePath),
                        ),
                    )
                    withContext(Dispatchers.Main) { notifier.onComplete(uri) }
                    SaveImageResult.Success(uri)
                } catch (e: Throwable) {
                    notifier.onError(e.message)
                    SaveImageResult.Error(e)
                }
            }.await()
            eventChannel.send(Event.SavedImage(result))
        }
    }

    /**
     * Shares the image of the selected page and notifies the UI with the path of the file to share.
     * The image must be first copied to the internal partition because there are many possible
     * formats it can come from, like a zipped chapter, in which case it's not possible to directly
     * get a path to the file and it has to be decompressed somewhere first. Only the last shared
     * image will be kept so it won't be taking lots of internal disk space.
     */
    fun shareImage(copyToClipboard: Boolean) {
        val page = (state.value.dialog as? Dialog.PageActions)?.page
        if (page?.status != Page.State.Ready) return
        val manga = manga ?: return

        val destDir = context.cacheImageDir

        val filename = generateFilename(manga, page)

        viewModelScope.launch(Dispatchers.IO) {
            try {
                destDir.deleteRecursively()
                val uri = imageSaver.save(
                    image = Image.Page(
                        inputStream = page.stream!!,
                        name = filename,
                        location = Location.Cache,
                    ),
                )
                eventChannel.send(if (copyToClipboard) Event.CopyImage(uri) else Event.ShareImage(uri, page))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.ERROR, e)
            }
        }
    }

    /**
     * Sets the image of the selected page as cover and notifies the UI of the result.
     */
    fun setAsCover() {
        val page = (state.value.dialog as? Dialog.PageActions)?.page
        if (page?.status != Page.State.Ready) return
        val manga = manga ?: return
        val stream = page.stream ?: return

        viewModelScope.launch {
            val result = appScope.async {
                try {
                    manga.editCover(coverManager, stream(), updateManga, coverCache)
                    if (manga.isLocal() || manga.favorite) {
                        SetAsCoverResult.Success
                    } else {
                        SetAsCoverResult.AddToLibraryFirst
                    }
                } catch (e: Exception) {
                    SetAsCoverResult.Error
                }
            }.await()
            eventChannel.send(Event.SetCoverResult(result))
        }
    }

    enum class SetAsCoverResult {
        Success,
        AddToLibraryFirst,
        Error,
    }

    sealed interface SaveImageResult {
        class Success(val uri: Uri) : SaveImageResult
        class Error(val error: Throwable) : SaveImageResult
    }

    /**
     * Starts the service that updates the last chapter read in sync services. This operation
     * will run in a background thread and errors are ignored.
     */
    private fun updateTrackChapterRead(readerChapter: ReaderChapter) {
        if (incognitoMode) return
        if (!trackPreferences.autoUpdateTrack.get()) return

        val manga = manga ?: return

        // Reading the last page and leaving right away is common, so it outlives the reader
        appScope.launch {
            trackChapter.await(context, manga.id, readerChapter.chapter.chapterNumber)
        }
    }

    /**
     * Remembers [chapters] to delete when the reader closes, so nothing is removed from disk while
     * chapters in the buffer may still be on screen.
     */
    private suspend fun stageChaptersForDeleteAfterReader(chapters: List<Chapter>) {
        deferredDeleteMutex.withLock {
            for (chapter in chapters) {
                deferredDeleteChapters[chapter.id] = chapter
            }
        }
    }

    /**
     * Enqueues these [chapters] to be deleted when [deletePendingChapters] is called. The download
     * manager handles persisting them across process deaths.
     */
    private suspend fun enqueueDeleteChapters(chapters: List<Chapter>) {
        val manga = manga ?: return
        downloadManager.enqueueChaptersToDelete(chapters, manga)
    }

    /**
     * Deletes all the pending chapters. This operation will run in a background thread and errors
     * are ignored.
     */
    private fun deletePendingChapters() {
        appScope.launch {
            // Progress writes started before leaving may still decide on the chapter just finished
            progressWrites.withLock {}
            val staged = deferredDeleteMutex.withLock {
                val chapters = deferredDeleteChapters.values.toList()
                deferredDeleteChapters.clear()
                chapters
            }
            if (staged.isNotEmpty()) {
                debugLog("delete_flush", "enqueue count=${staged.size} ids=${staged.map { it.id }}")
                enqueueDeleteChapters(staged)
            }
            downloadManager.deletePendingChapters()
            debugLog("delete_flush", "disk delete finished")
        }
    }

    @Immutable
    data class State(
        val manga: Manga? = null,
        val source: Source? = null,
        val initError: Throwable? = null,
        val viewerChapters: ViewerChapters? = null,
        val bookmarked: Boolean = false,
        val isLoadingAdjacentChapter: Boolean = false,
        val currentPage: Int = -1,
        val dialog: Dialog? = null,
        val menuVisible: Boolean = false,
        val displayedChapter: ReaderChapter? = null,
        val continuousJoinLoadingEarlier: ReaderChapter? = null,
        val continuousJoinLoadingLater: ReaderChapter? = null,
    ) {
        val currentChapter: ReaderChapter?
            get() = displayedChapter ?: viewerChapters?.currChapter

        val totalPages: Int
            get() = currentChapter?.pages?.size ?: -1
    }

    sealed interface Dialog {
        data object Settings : Dialog
        data object ReadingModeSelect : Dialog
        data object OrientationModeSelect : Dialog
        data class PageActions(val page: ReaderPage) : Dialog
    }

    sealed interface Event {
        data object ReloadViewerChapters : Event
        data object PageChanged : Event
        data class SetOrientation(val orientation: Int) : Event
        data class SetCoverResult(val result: SetAsCoverResult) : Event

        data class SavedImage(val result: SaveImageResult) : Event
        data class ShareImage(val uri: Uri, val page: ReaderPage) : Event
        data class CopyImage(val uri: Uri) : Event
    }
}

private val PROGRESS_SAVE_DELAY = 2.seconds
private const val EXPAND_VIEWER_WINDOW_DEBOUNCE_MS = 400L
