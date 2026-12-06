package eu.kanade.tachiyomi.ui.anilistwishlist.search

import androidx.paging.PagingSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga

class AnilistWishlistSearchPagingSourceTest {

    @Test
    fun `deduplicates manga across english and romaji queries and across pages`() = runTest {
        val pagesByQuery = mapOf(
            ("English Title" to 1) to MangasPage(
                listOf(sManga("/manga/1", "One"), sManga("/manga/2", "Two")),
                hasNextPage = true,
            ),
            ("Romaji Title" to 1) to MangasPage(
                listOf(sManga("/manga/2", "Two"), sManga("/manga/3", "Three")),
                hasNextPage = true,
            ),
            ("English Title" to 2) to MangasPage(
                listOf(sManga("/manga/3", "Three"), sManga("/manga/4", "Four")),
                hasNextPage = false,
            ),
            ("Romaji Title" to 2) to MangasPage(
                listOf(sManga("/manga/1", "One"), sManga("/manga/5", "Five")),
                hasNextPage = false,
            ),
        )
        val source = fakeSource(pagesByQuery)
        val networkToLocalManga = mockk<NetworkToLocalManga>()
        coEvery { networkToLocalManga(any<List<Manga>>()) } answers { firstArg() }

        val pagingSource = WishlistSearchPagingSource(
            source = source,
            queries = listOf("English Title", "Romaji Title"),
            filters = FilterList(),
            networkToLocalManga = networkToLocalManga,
        )

        val firstPage = pagingSource.load(
            PagingSource.LoadParams.Refresh(
                key = null,
                loadSize = 25,
                placeholdersEnabled = false,
            ),
        )
        assertTrue(firstPage is PagingSource.LoadResult.Page)
        firstPage as PagingSource.LoadResult.Page
        assertEquals(listOf("/manga/1", "/manga/2", "/manga/3"), firstPage.data.map { it.url })

        val secondPage = pagingSource.load(
            PagingSource.LoadParams.Append(
                key = firstPage.nextKey!!,
                loadSize = 25,
                placeholdersEnabled = false,
            ),
        )
        assertTrue(secondPage is PagingSource.LoadResult.Page)
        secondPage as PagingSource.LoadResult.Page
        assertEquals(listOf("/manga/4", "/manga/5"), secondPage.data.map { it.url })
        assertNull(secondPage.nextKey)
    }

    private fun sManga(url: String, title: String) = SManga.create().apply {
        this.url = url
        this.title = title
    }

    private fun fakeSource(pagesByQuery: Map<Pair<String, Int>, MangasPage>) = object : Source {
        override val id: Long = 10L
        override val name: String = "FakeSource"
        override val supportsLatest: Boolean = false

        override suspend fun getPopularManga(page: Int): MangasPage = error("unused")
        override suspend fun getLatestUpdates(page: Int): MangasPage = error("unused")
        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage {
            return pagesByQuery[query to page] ?: MangasPage(emptyList(), hasNextPage = false)
        }
        override suspend fun getMangaUpdate(
            manga: SManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ): SMangaUpdate = error("unused")
        override suspend fun getPageList(chapter: SChapter): List<Page> = error("unused")
    }
}
