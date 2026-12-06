package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ContinuousJoinScrollTest {

    @Test
    fun `reaching the start inserts the whole missing margin`() {
        val chapters = readerChapters(1..20)
        val step = ContinuousJoinScroll.nextExpandStep(
            chapterList = chapters,
            currentJoined = chapters.subList(9, 15),
            desiredJoined = chapters.subList(5, 15),
            atStripStart = true,
            atStripEnd = false,
        )

        step?.direction shouldBe ContinuousJoinScroll.ExpandDirection.EARLIER
        step?.chapters?.map { it.chapter.chapterNumber } shouldContainExactly listOf(6.0, 7.0, 8.0, 9.0)
        step?.joined?.map { it.chapter.chapterNumber } shouldContainExactly
            (6..15).map { it.toDouble() }
    }

    @Test
    fun `a covered margin does not rebuild`() {
        val chapters = readerChapters(1..20)
        val joined = chapters.subList(5, 15)
        ContinuousJoinScroll.nextExpandStep(
            chapterList = chapters,
            currentJoined = joined,
            desiredJoined = joined,
            atStripStart = true,
            atStripEnd = true,
        ) shouldBe null
    }

    private fun readerChapters(numbers: IntRange): List<ReaderChapter> {
        return numbers.map { number ->
            ReaderChapter(Chapter.create().copy(id = number.toLong(), chapterNumber = number.toDouble()))
        }
    }
}
