package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import eu.kanade.tachiyomi.source.Source
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.Manga

class LinkedSourceRankingTest {
    @Test
    fun `matches move ahead in stable order without hiding pending or failed sources`() {
        val sources = (1L..5L).map { sourceId -> mockk<Source> { every { id } returns sourceId } }
        val items = sources.associateWith {
            when (it.id) {
                4L -> SearchItemResult.Loading
                5L -> SearchItemResult.Error(Exception())
                else -> SearchItemResult.Success(listOf(Manga.create()))
            }
        }
        val state = SearchViewModel.State(items = items)
        val ranked = state.copy(matchingSourceIds = setOf(3L, 2L))
        state.filteredItems.keys.map { it.id } shouldBe listOf(1L, 2L, 3L, 4L, 5L)
        ranked.filteredItems.keys.map { it.id } shouldBe listOf(2L, 3L, 1L, 4L, 5L)
        ranked.copy(onlyShowHasResults = true).filteredItems.keys.map { it.id } shouldBe listOf(2L, 3L, 1L)
    }
}
