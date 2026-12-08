package mihon.desktop.ui.manga

import io.kotest.matchers.shouldBe
import mihon.domain.discover.matchingSearch
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import kotlin.time.Instant

class ChapterListQueryTest {

    private fun chapter(
        number: Double,
        name: String = "Capítulo $number",
        sourceOrder: Long = 0,
        read: Boolean = false,
        scanlator: String? = null,
        uploadedAt: Long? = null,
    ): Chapter = Chapter.create().copy(
        id = (number * 10).toLong(),
        chapterNumber = number,
        name = name,
        sourceOrder = sourceOrder,
        read = read,
        scanlator = scanlator,
        dateUpload = uploadedAt?.let(Instant::fromEpochMilliseconds),
    )

    private fun List<Chapter>.numbers() = map { it.chapterNumber }

    @Test
    fun `numeric search finds that chapter and its parts, not longer numbers`() {
        val chapters = listOf(chapter(112.0), chapter(12.5), chapter(12.0), chapter(1.0))

        chapters.matchingSearch("12").numbers() shouldBe listOf(12.5, 12.0)
        chapters.matchingSearch(" 12,5 ").numbers() shouldBe listOf(12.5)
    }

    @Test
    fun `numeric search falls back to the name when a chapter has no number`() {
        val chapters = listOf(chapter(-1.0, name = "Extra 7"), chapter(3.0))

        chapters.matchingSearch("7").map { it.name } shouldBe listOf("Extra 7")
    }

    @Test
    fun `text search ignores case and accents and looks at the scanlator`() {
        val chapters = listOf(
            chapter(1.0, name = "A Última Batalha"),
            chapter(2.0, scanlator = "Última Scan"),
            chapter(3.0),
        )

        chapters.matchingSearch("ultima").numbers() shouldBe listOf(1.0, 2.0)
        chapters.matchingSearch("  ").numbers() shouldBe listOf(1.0, 2.0, 3.0)
    }

    @Test
    fun `sorts by source order in both directions`() {
        val chapters =
            listOf(chapter(1.0, sourceOrder = 2), chapter(3.0, sourceOrder = 0), chapter(2.0, sourceOrder = 1))

        chapters.sortedFor(ChapterSort.NewestFirst).numbers() shouldBe listOf(3.0, 2.0, 1.0)
        chapters.sortedFor(ChapterSort.OldestFirst).numbers() shouldBe listOf(1.0, 2.0, 3.0)
    }

    @Test
    fun `sorts by upload date with undated chapters last`() {
        val chapters = listOf(
            chapter(1.0, sourceOrder = 0),
            chapter(2.0, sourceOrder = 1, uploadedAt = 1_000),
            chapter(3.0, sourceOrder = 2, uploadedAt = 2_000),
        )

        chapters.sortedFor(ChapterSort.UploadDate).numbers() shouldBe listOf(3.0, 2.0, 1.0)
    }

    @Test
    fun `puts unread chapters first in reading order`() {
        val chapters = listOf(
            chapter(3.0, sourceOrder = 0),
            chapter(2.0, sourceOrder = 1),
            chapter(1.0, sourceOrder = 2, read = true),
        )

        chapters.sortedFor(ChapterSort.UnreadFirst).numbers() shouldBe listOf(2.0, 3.0, 1.0)
    }

    @Test
    fun `reads the number from the name when the source gives none`() {
        val browsable = chapter(-1.0, name = "Capítulo 0: Capítulo 0.01").forBrowsing("Berserk")

        browsable.name shouldBe "Capítulo 0.01"
        browsable.chapterNumber shouldBe 0.01
    }

    @Test
    fun `keeps a chapter subtitle and the number given by the source`() {
        val browsable = chapter(5.0, name = "Capítulo 5: Os 100 guerreiros").forBrowsing("Berserk")

        browsable.name shouldBe "Capítulo 5: Os 100 guerreiros"
        browsable.chapterNumber shouldBe 5.0
    }
}
