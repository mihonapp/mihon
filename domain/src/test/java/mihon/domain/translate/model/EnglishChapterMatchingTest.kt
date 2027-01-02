package mihon.domain.translate.model

import io.kotest.matchers.shouldBe
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ContentAccess

class EnglishChapterMatchingTest {

    private val original = chapter(id = 1, number = "5", volume = "2")

    @Test
    fun `matches by number when the volumes differ`() {
        val english = listOf(chapter(id = 10, number = "4"), chapter(id = 11, number = "5", volume = "1"))
        english.findSameChapter(original)?.id shouldBe 11
    }

    @Test
    fun `prefers the chapter of the same volume`() {
        val english = listOf(
            chapter(id = 10, number = "5", volume = "1"),
            chapter(id = 11, number = "5", volume = "2"),
        )
        english.findSameChapter(original)?.id shouldBe 11
    }

    @Test
    fun `skips chapters in other languages and locked ones`() {
        val english = listOf(
            chapter(id = 10, number = "5").copy(language = "fr"),
            chapter(id = 11, number = "5").copy(contentAccess = ContentAccess.Locked),
            chapter(id = 12, number = "5").copy(language = "en-us"),
        )
        english.findSameChapter(original)?.id shouldBe 12
    }

    @Test
    fun `finds nothing for a chapter without a number`() {
        listOf(chapter(id = 10, number = null)).findSameChapter(chapter(id = 1, number = null)) shouldBe null
    }

    private fun chapter(id: Long, number: String?, volume: String? = null) = Chapter.create().copy(
        id = id,
        number = number?.let(::ordinal),
        volume = volume?.let(::ordinal),
    )

    private fun ordinal(value: String): MangaOrdinal = MangaOrdinal(value)
}
