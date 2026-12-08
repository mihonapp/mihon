package mihon.domain.discover

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SourceFiltersTest {

    private class Genre(name: String) : Filter.TriState(name)

    private class FakeSource(private val filters: () -> FilterList) : CatalogueSource {
        override val id = 1L
        override val name = "Fake"
        override val lang = "en"
        override val supportsLatest = false
        override fun getFilterList() = filters()
    }

    @Test
    fun `searches without filters when the source fails to build them`() {
        val source = FakeSource { throw NullPointerException("bundled file missing") }

        source.searchFilters(ContentFilterConfig()).size shouldBe 0
    }

    @Test
    fun `applies the content filter to the source filters`() {
        val hentai = Genre("Hentai")
        val source = FakeSource { FilterList(hentai) }

        source.searchFilters(ContentFilterConfig(hideHentai = true))

        hentai.state shouldBe Filter.TriState.STATE_EXCLUDE
    }
}
