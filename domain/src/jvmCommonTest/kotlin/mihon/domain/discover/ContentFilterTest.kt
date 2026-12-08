package mihon.domain.discover

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ContentFilterTest {

    @Test
    fun `default filter hides hentai, ecchi, suggestive, and NSFW extensions while keeping Berserk visible`() {
        val filter = ContentFilterConfig(hideHentai = true, hideViolence = false)

        filter.shouldHideManga(title = "Trapped in the Academy’s Eroge").shouldBeTrue()
        filter.shouldHideManga(title = "Hentai Anthology").shouldBeTrue()
        filter.shouldHideManga(title = "Itoko no Onee-chan ni Amaechau?", genre = "Comédia, Ecchi, Romance")
            .shouldBeTrue()
        filter.shouldHideManga(title = "Mato Seihei no Slave", genre = "Ação, Ecchi, Harém").shouldBeTrue()
        filter.shouldHideManga(title = "Some Manga", genre = "Romance, Adulto").shouldBeTrue()
        filter.shouldHideExtension(isNsfw = true, name = "Generic Source").shouldBeTrue()
        filter.shouldHideExtension(isNsfw = false, name = "HentaiRead").shouldBeTrue()

        filter.shouldHideManga(title = "Berserk", genre = "Action, Gore, Seinen").shouldBeFalse()
        filter.shouldHideManga(title = "One Piece", genre = "Action, Adventure, Shounen").shouldBeFalse()
        filter.shouldHideExtension(isNsfw = false, name = "Manga Livre Blog").shouldBeFalse()
    }

    @Test
    fun `violence filter hides gore and violence tags when enabled`() {
        val filter = ContentFilterConfig(hideHentai = true, hideViolence = true)

        filter.shouldHideManga(title = "Berserk", genre = "Action, Gore, Seinen").shouldBeTrue()
        filter.shouldHideManga(title = "Dark Tale", genre = "Violência, Ação").shouldBeTrue()
        filter.shouldHideManga(title = "Blue Lock", genre = "Sports, Shounen").shouldBeFalse()
    }

    @Test
    fun `disabling both filters allows all mangas and extensions`() {
        val filter = ContentFilterConfig(hideHentai = false, hideViolence = false)

        filter.shouldHideManga(title = "Hentai Anthology", genre = "Ecchi, Hentai, Gore").shouldBeFalse()
        filter.shouldHideExtension(isNsfw = true, name = "HentaiRead").shouldBeFalse()
    }

    @Test
    fun `applyToFilterList excludes matching TriState genres`() {
        class TestGenre(name: String) : Filter.TriState(name)
        class TestGenreGroup(genres: List<TestGenre>) : Filter.Group<TestGenre>("Gêneros", genres)

        val ecchi = TestGenre("Ecchi")
        val hentai = TestGenre("Hentai")
        val gore = TestGenre("Gore")
        val action = TestGenre("Ação")
        val list = FilterList(TestGenreGroup(listOf(ecchi, hentai, gore, action)))

        val filter = ContentFilterConfig(hideHentai = true, hideViolence = false)
        filter.applyToFilterList(list).shouldBeTrue()

        ecchi.state shouldBe Filter.TriState.STATE_EXCLUDE
        hentai.state shouldBe Filter.TriState.STATE_EXCLUDE
        gore.state shouldBe Filter.TriState.STATE_IGNORE
        action.state shouldBe Filter.TriState.STATE_IGNORE
    }
}
