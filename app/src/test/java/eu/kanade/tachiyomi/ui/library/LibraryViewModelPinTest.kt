package eu.kanade.tachiyomi.ui.library

import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.chapter.interactor.SetReadStatus
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.track.TrackerManager
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.chapter.interactor.GetBookmarkedChaptersByMangaId
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.history.interactor.GetNextChapters
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracksPerManga
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelPinTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setMainDispatcher() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `successful pin clears the original selection`() = runTest(dispatcher) {
        val updateManga = mockk<UpdateManga>()
        val write = CompletableDeferred<Boolean>()
        coEvery { updateManga.awaitAll(any()) } coAnswers { write.await() }
        val viewModel = libraryViewModel(updateManga)
        backgroundScope.launch { viewModel.state.collect {} }
        val manga = viewModel.readyLibraryManga(id = 1)

        viewModel.toggleSelection(uncategorized, manga)
        viewModel.awaitSelection(setOf(1L))
        viewModel.pinSelection(true)
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.state.value.selection shouldBe setOf(1L)

        write.complete(true)
        viewModel.awaitSelection(emptySet())

        viewModel.state.value.selection shouldBe emptySet()
    }

    @Test
    fun `failed pin keeps the original selection`() = runTest(dispatcher) {
        val updateManga = mockk<UpdateManga>()
        coEvery { updateManga.awaitAll(any()) } returns false
        val viewModel = libraryViewModel(updateManga)
        backgroundScope.launch { viewModel.state.collect {} }
        val manga = viewModel.readyLibraryManga(id = 1)

        viewModel.toggleSelection(uncategorized, manga)
        viewModel.awaitSelection(setOf(1L))
        viewModel.pinSelection(true)
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.state.value.selection shouldBe setOf(1L)
    }

    @Test
    fun `failed pin emits the internal error event`() = runTest(dispatcher) {
        val updateManga = mockk<UpdateManga>()
        coEvery { updateManga.awaitAll(any()) } returns false
        val viewModel = libraryViewModel(updateManga)
        backgroundScope.launch { viewModel.state.collect {} }
        val manga = viewModel.readyLibraryManga(id = 1)
        val event = async { viewModel.events.first() }

        viewModel.toggleSelection(uncategorized, manga)
        viewModel.awaitSelection(setOf(1L))
        viewModel.pinSelection(true)

        event.await() shouldBe LibraryViewModel.Event.InternalError
    }

    @Test
    fun `successful pin does not clear a newer selection`() = runTest(dispatcher) {
        val updateManga = mockk<UpdateManga>()
        val write = CompletableDeferred<Boolean>()
        coEvery { updateManga.awaitAll(any()) } coAnswers { write.await() }
        val viewModel = libraryViewModel(updateManga)
        backgroundScope.launch { viewModel.state.collect {} }
        val first = viewModel.readyLibraryManga(id = 1)
        val second = libraryManga(id = 2)

        viewModel.toggleSelection(uncategorized, first)
        viewModel.awaitSelection(setOf(1L))
        viewModel.pinSelection(true)
        viewModel.toggleSelection(uncategorized, first)
        viewModel.toggleSelection(uncategorized, second)
        viewModel.awaitSelection(setOf(2L))
        write.complete(true)
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.state.value.selection shouldBe setOf(2L)
    }

    private fun TestScope.libraryViewModel(updateManga: UpdateManga): LibraryViewModel {
        val libraryManga = listOf(libraryManga(1), libraryManga(2))
        val getLibraryManga = mockk<GetLibraryManga>()
        every { getLibraryManga.subscribe() } returns flowOf(libraryManga)

        val getCategories = mockk<GetCategories>()
        every { getCategories.subscribe() } returns flowOf(listOf(uncategorized))

        val downloadChanges = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        val downloadCache = mockk<DownloadCache>()
        every { downloadCache.changes } returns downloadChanges

        val downloadManager = mockk<DownloadManager>()
        every { downloadManager.getDownloadCounts(any()) } answers {
            firstArg<List<Manga>>().associate { it.id to 0 }
        }

        val sourceManager = mockk<SourceManager>()
        coEvery { sourceManager.getOrStub(any()) } returns StubSource(
            id = 1,
            language = "en",
            name = "MangaDex",
        )

        val trackerManager = mockk<TrackerManager>()
        every { trackerManager.loggedInTrackersFlow() } returns flowOf(emptyList())

        val downloadedOnly = mockk<Preference<Boolean>>()
        every { downloadedOnly.changes() } returns flowOf(false)
        val preferences = mockk<BasePreferences>()
        every { preferences.downloadedOnly } returns downloadedOnly

        return LibraryViewModel(
            appScope = this,
            getLibraryManga = getLibraryManga,
            getCategories = getCategories,
            getTracksPerManga = mockk(relaxed = true),
            getNextChapters = mockk(relaxed = true),
            getChaptersByMangaId = mockk(relaxed = true),
            getBookmarkedChaptersByMangaId = mockk(relaxed = true),
            setReadStatus = mockk(relaxed = true),
            updateManga = updateManga,
            setMangaCategories = mockk(relaxed = true),
            preferences = preferences,
            libraryPreferences = LibraryPreferences(InMemoryPreferenceStore()),
            coverCache = mockk(relaxed = true),
            sourceManager = sourceManager,
            downloadManager = downloadManager,
            downloadCache = downloadCache,
            trackerManager = trackerManager,
        )
    }

    private suspend fun LibraryViewModel.readyLibraryManga(id: Long): LibraryManga {
        state.first { item -> item.libraryData.favoritesById.containsKey(id) }
        return libraryManga(id)
    }

    private suspend fun LibraryViewModel.awaitSelection(selection: Set<Long>) {
        state.first { it.selection == selection }
    }

    private fun libraryManga(id: Long): LibraryManga {
        return LibraryManga(
            manga = Manga.create().copy(
                id = id,
                source = 1,
                title = "Title $id",
                favoriteAt = Instant.fromEpochMilliseconds(1),
            ),
            categories = listOf(0L),
            totalChapters = 1,
            readCount = 0,
            bookmarkCount = 0,
            latestUpload = null,
            chapterFetchedAt = null,
            lastRead = null,
        )
    }

    private companion object {
        val uncategorized = Category(
            id = 0,
            name = "Default",
            order = 0,
            flags = 0,
        )
    }
}
