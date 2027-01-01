package mihon.feature.sharelink

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test

class MangaShareLinkTest {

    private val link = MangaShareLink(
        sourceId = 2499283573021220255,
        url = "/manga/one-piece?lang=en&page=1#top",
        title = "One Piece: Tom & Jerry #1 + more",
        sourceName = "MangaDex",
    )

    @Test
    fun `a link reads back as the same series`() {
        MangaShareLink.parse(link.toString()) shouldBe link
    }

    @Test
    fun `a link uses the mihon manga scheme and encodes spaces for a URI`() {
        val text = link.toString()
        text shouldStartWith "mihon://manga?source=2499283573021220255&"
        text.contains(' ') shouldBe false
        text.contains('+') shouldBe false
    }

    @Test
    fun `non-Latin titles and names survive`() {
        val japanese = link.copy(title = "ワンピース", sourceName = "ニコニコ静画", url = "/漫画/1")
        MangaShareLink.parse(japanese.toString()) shouldBe japanese
    }

    @Test
    fun `negative source ids survive`() {
        val negative = link.copy(sourceId = -4281302640567898131)
        MangaShareLink.parse(negative.toString()) shouldBe negative
    }

    @Test
    fun `a link missing any part isn't a share link`() {
        val complete = "mihon://manga?source=1&url=%2Fa&title=A&sourceName=B"
        MangaShareLink.parse(complete) shouldBe MangaShareLink(sourceId = 1, url = "/a", title = "A", sourceName = "B")

        MangaShareLink.parse(complete.replace("source=1&", "")) shouldBe null
        MangaShareLink.parse(complete.replace("source=1", "source=abc")) shouldBe null
        MangaShareLink.parse(complete.replace("url=%2Fa", "url=")) shouldBe null
        MangaShareLink.parse(complete.replace("&title=A", "")) shouldBe null
        MangaShareLink.parse(complete.replace("&sourceName=B", "")) shouldBe null
        MangaShareLink.parse(complete.replace("title=A", "title=%zz")) shouldBe null
        MangaShareLink.parse("mihon://manga") shouldBe null
    }

    @Test
    fun `other links aren't share links`() {
        MangaShareLink.parse("mihon://extension-store?url=https%3A%2F%2Fexample.org") shouldBe null
        MangaShareLink.parse("https://manga?source=1&url=%2Fa") shouldBe null
        MangaShareLink.parse("not a link") shouldBe null
        MangaShareLink.parse("") shouldBe null
    }
}
