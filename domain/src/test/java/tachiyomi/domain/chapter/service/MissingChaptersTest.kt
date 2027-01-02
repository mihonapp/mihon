package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.chapter.model.Chapter

@Execution(ExecutionMode.CONCURRENT)
class MissingChaptersTest {

    @Test
    fun `missingChaptersCount returns 0 when empty list`() {
        emptyList<Double>().missingChaptersCount() shouldBe 0
    }

    @Test
    fun `missingChaptersCount returns 0 when all unknown chapter numbers`() {
        listOf(-1.0, -1.0, -1.0).missingChaptersCount() shouldBe 0
    }

    @Test
    fun `missingChaptersCount handles repeated base chapter numbers`() {
        listOf(1.0, 1.0, 1.1, 1.5, 1.6, 1.99).missingChaptersCount() shouldBe 0
    }

    @Test
    fun `missingChaptersCount returns number of missing chapters`() {
        listOf(-2.0, -1.0, 1.0, 2.0, 2.2, 4.0, 6.0, 10.0, 11.0).missingChaptersCount() shouldBe 5
    }

    @Test
    fun `calculateChapterGap returns difference`() {
        calculateChapterGap(chapter(10.0), chapter(9.0)) shouldBe 0f
        calculateChapterGap(chapter(10.0), chapter(8.0)) shouldBe 1f
        calculateChapterGap(chapter(10.0), chapter(8.5)) shouldBe 1f
        calculateChapterGap(chapter(10.0), chapter(1.1)) shouldBe 8f

        calculateChapterGap(10.0, 9.0) shouldBe 0f
        calculateChapterGap(10.0, 8.0) shouldBe 1f
        calculateChapterGap(10.0, 8.5) shouldBe 1f
        calculateChapterGap(10.0, 1.1) shouldBe 8f
    }

    @Test
    fun `calculateChapterGap returns 0 if either are not valid chapter numbers`() {
        calculateChapterGap(chapter(-1.0), chapter(10.0)) shouldBe 0
        calculateChapterGap(chapter(99.0), chapter(-1.0)) shouldBe 0

        calculateChapterGap(-1.0, 10.0) shouldBe 0
        calculateChapterGap(99.0, -1.0) shouldBe 0
    }

    @Test
    fun `missingCounts and gaps work for volume-only chapters`() {
        val chapters = listOf(chapter(volume = 1.0), chapter(volume = 3.0), chapter(volume = 5.0))
        chapters.missingCounts() shouldBe MissingCounts(volumes = 2)
        calculateChapterGapInfo(chapter(volume = 3.0), chapter(volume = 1.0)) shouldBe ChapterGap(1, isVolume = true)
        calculateChapterGapInfo(chapter(volume = 2.0), chapter(volume = 1.0)) shouldBe ChapterGap(0, isVolume = true)
    }

    @Test
    fun `mixed volume and chapter transitions report only missing volumes`() {
        val withVolumeGap = listOf(chapter(volume = 1.0), chapter(volume = 3.0, number = 10.0))
        withVolumeGap.missingCounts() shouldBe MissingCounts(volumes = 1)
        calculateChapterGapInfo(chapter(volume = 3.0, number = 10.0), chapter(volume = 1.0)) shouldBe
            ChapterGap(1, isVolume = true)

        val chapterToVolume = listOf(chapter(volume = 1.0, number = 1.0), chapter(volume = 3.0))
        chapterToVolume.missingCounts() shouldBe MissingCounts(volumes = 1)

        val noVolumeOnChapter = listOf(chapter(volume = 1.0), chapter(number = 10.0), chapter(number = 11.0))
        noVolumeOnChapter.missingCounts() shouldBe MissingCounts()
    }

    private fun chapter(number: Double? = null, volume: Double? = null) = Chapter.create().copy(
        volume = volume?.let(ChapterRecognition::fromDouble),
        number = number?.let(ChapterRecognition::fromDouble),
    )
}
