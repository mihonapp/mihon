package mihon.desktop.ui.home

import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.shouldBe
import mihon.desktop.ui.util.ContentFilterConfig
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.Manga

class HomeRecommendationsTest {

    private fun manga(
        title: String,
        genre: List<String>? = null,
        source: Long = 1L,
        url: String = "/$title",
    ): Manga = Manga.create().copy(title = title, genre = genre, source = source, url = url)

    private fun sourceItem(title: String, sourceId: Long = 1L, url: String = "/$title", genre: String? = null) =
        RecommendedItem(
            title = title,
            coverUrl = null,
            genre = genre,
            target = RecommendationTarget.Source(
                sourceId,
                SManga.create().apply {
                    this.title = title
                    this.url = url
                },
            ),
        )

    private fun searchItem(title: String) = RecommendedItem(title, null, null, RecommendationTarget.Search(title))

    private val noFilter = ContentFilterConfig(hideHentai = false, hideViolence = false)

    @Test
    fun `ranks genres by how many library entries have them`() {
        val library = listOf(
            manga("A", listOf("Ação", "Comédia")),
            manga("B", listOf("acao", "Drama")),
            manga("C", listOf("Comédia", "Ação")),
        )

        topGenres(library, limit = 2) shouldBe listOf("Ação", "Comédia")
    }

    @Test
    fun `counts a genre repeated within one entry once`() {
        val library = listOf(
            manga("A", listOf("Drama", "drama", "Drama")),
            manga("B", listOf("Romance")),
            manga("C", listOf("Romance")),
        )

        topGenres(library, limit = 1) shouldBe listOf("Romance")
    }

    @Test
    fun `ignores blank genres and entries without genres`() {
        topGenres(listOf(manga("A", listOf(" ", "")), manga("B")), limit = 3) shouldBe emptyList()
    }

    @Test
    fun `picks distinct recent titles`() {
        seedTitles(listOf("Berserk", "berserk", "", "Vagabond", "Monster"), limit = 2) shouldBe
            listOf("Berserk", "Vagabond")
    }

    @Test
    fun `hides entries already in the library by source or by title`() {
        val library = listOf(manga("Berserk", source = 1L, url = "/b"), manga("Outro nome", source = 2L, url = "/v"))
        val items = listOf(
            sourceItem("Berserk (Deluxe)", sourceId = 1L, url = "/b"),
            searchItem("BERSERK"),
            sourceItem("Vagabond", sourceId = 3L, url = "/v"),
        )

        visibleRecommendations(items, library, noFilter).map { it.title } shouldBe listOf("Vagabond")
    }

    @Test
    fun `hides entries caught by the content filter`() {
        val items = listOf(sourceItem("Limpo", genre = "Drama"), sourceItem("Outro", genre = "Hentai"))

        visibleRecommendations(items, emptyList(), ContentFilterConfig(hideHentai = true)).map { it.title } shouldBe
            listOf("Limpo")
    }

    @Test
    fun `shows each title once`() {
        val items = listOf(searchItem("Monster"), sourceItem("monster"))

        visibleRecommendations(items, emptyList(), noFilter).size shouldBe 1
    }
}
