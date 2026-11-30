package eu.kanade.tachiyomi.ui.browse.migration.manga

import eu.kanade.tachiyomi.source.Source
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

class MigrateMangaViewModelTest {

    private val mainDispatcher = UnconfinedTestDispatcher()
    private val sourceId = 1L

    private lateinit var sourceManager: SourceManager
    private lateinit var getFavorites: GetFavorites
    private lateinit var favoritesFlow: MutableStateFlow<List<Manga>>
    private lateinit var viewModel: MigrateMangaViewModel

    private val mangaA = Manga.create().copy(id = 1L, title = "Alpha", source = sourceId)
    private val mangaB = Manga.create().copy(id = 2L, title = "Beta", source = sourceId)
    private val mangaC = Manga.create().copy(id = 3L, title = "Gamma", source = sourceId)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        sourceManager = mockk()
        getFavorites = mockk()
        favoritesFlow = MutableStateFlow(listOf(mangaC, mangaA, mangaB))

        coEvery { sourceManager.getOrStub(sourceId) } returns mockk<Source>()
        every { getFavorites.subscribe(sourceId) } returns favoritesFlow

        viewModel = MigrateMangaViewModel(
            sourceId = sourceId,
            sourceManager = sourceManager,
            getFavorites = getFavorites,
        )
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `selectAll, invertSelection, toggleSelection, and clearSelection update selection`() = runBlocking {
        val collector = launch { viewModel.state.collect() }
        try {
            val loaded = viewModel.state.first { !it.isLoading }
            assertEquals(listOf(mangaA, mangaB, mangaC), loaded.titles)
            assertEquals(emptySet<Long>(), loaded.selection)

            viewModel.selectAll()
            val allSelected = viewModel.state.first { it.selection == setOf(1L, 2L, 3L) }
            assertTrue(allSelected.selectionMode)

            viewModel.toggleSelection(mangaB)
            val afterToggle = viewModel.state.first { it.selection == setOf(1L, 3L) }
            assertTrue(afterToggle.selectionMode)

            viewModel.invertSelection()
            val inverted = viewModel.state.first { it.selection == setOf(2L) }
            assertTrue(inverted.selectionMode)

            viewModel.clearSelection()
            val cleared = viewModel.state.first { it.selection.isEmpty() }
            assertFalse(cleared.selectionMode)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `removed favorite is dropped from selection`() = runBlocking {
        val collector = launch { viewModel.state.collect() }
        try {
            viewModel.state.first { !it.isLoading }
            viewModel.selectAll()
            viewModel.state.first { it.selection == setOf(1L, 2L, 3L) }

            favoritesFlow.value = listOf(mangaA, mangaC)
            val updated = viewModel.state.first { it.titles.size == 2 && it.selection == setOf(1L, 3L) }
            assertEquals(setOf(1L, 3L), updated.selection)
        } finally {
            collector.cancel()
        }
    }
}
