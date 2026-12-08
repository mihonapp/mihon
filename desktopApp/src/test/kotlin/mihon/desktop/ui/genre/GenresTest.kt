package mihon.desktop.ui.genre

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class GenresTest {

    private class Genre(name: String) : Filter.TriState(name)
    private class Tag(name: String) : Filter.CheckBox(name)
    private class Genres(genres: List<Filter<*>>) : Filter.Group<Filter<*>>("Gêneros", genres)

    @Test
    fun `adds a genre to the favorites`() {
        toggledFavorite(listOf("Ação"), " Drama ") shouldBe listOf("Ação", "Drama")
    }

    @Test
    fun `removes a favorite whatever its accents or case`() {
        toggledFavorite(listOf("Ação", "Drama"), "acao") shouldBe listOf("Drama")
    }

    @Test
    fun `ignores a blank genre`() {
        toggledFavorite(listOf("Ação"), "  ") shouldBe listOf("Ação")
    }

    @Test
    fun `puts favorites before library genres without repeats`() {
        mergeGenres(listOf("Mecha"), listOf("Ação", "mecha", "Drama"), limit = 3) shouldBe
            listOf("Mecha", "Ação", "Drama")
    }

    @Test
    fun `limits how many genres are merged`() {
        mergeGenres(listOf("A", "B"), listOf("C"), limit = 2) shouldBe listOf("A", "B")
    }

    @Test
    fun `includes a matching tri-state genre filter inside a group`() {
        val acao = Genre("Ação")
        val filters = FilterList(Genres(listOf(Genre("Drama"), acao)))

        includeGenreFilter(filters, "acao") shouldBe true
        acao.state shouldBe Filter.TriState.STATE_INCLUDE
    }

    @Test
    fun `checks a matching checkbox filter`() {
        val tag = Tag("Romance")

        includeGenreFilter(FilterList(tag), "Romance") shouldBe true
        tag.state shouldBe true
    }

    @Test
    fun `reports when the source has no filter for the genre`() {
        val drama = Genre("Drama")

        includeGenreFilter(FilterList(drama), "Mecha") shouldBe false
        drama.state shouldBe Filter.TriState.STATE_IGNORE
    }
}
