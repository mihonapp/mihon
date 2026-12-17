package eu.kanade.tachiyomi.util.chapter

import io.kotest.matchers.collections.shouldContainExactly
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ChapterRemoveDuplicatesTest {

    @Test
    fun `keeps one chapter per number, preferring the current one`() {
        val first = chapter(1, 1.0, "A")
        val duplicate = chapter(2, 1.0, "B")
        val next = chapter(3, 2.0, "A")

        listOf(first, duplicate, next).removeDuplicates(duplicate) shouldContainExactly listOf(duplicate, next)
    }

    @Test
    fun `prefers the current chapter's scanlator`() {
        val current = chapter(1, 1.0, "B")
        val other = chapter(2, 2.0, "A")
        val sameScanlator = chapter(3, 2.0, "B")

        listOf(current, other, sameScanlator).removeDuplicates(current) shouldContainExactly
            listOf(current, sameScanlator)
    }

    @Test
    fun `keeps every chapter without a recognized number`() {
        val volume1 = chapter(1, -1.0)
        val volume2 = chapter(2, -1.0)
        val volume3 = chapter(3, -1.0)

        listOf(volume1, volume2, volume3).removeDuplicates(volume1) shouldContainExactly
            listOf(volume1, volume2, volume3)
    }

    @Test
    fun `keeps chapters without a recognized number in their place`() {
        val chapter1 = chapter(1, 1.0, "A")
        val duplicate1 = chapter(2, 1.0, "B")
        val volume = chapter(3, -1.0)
        val chapter2 = chapter(4, 2.0, "A")

        listOf(chapter1, duplicate1, volume, chapter2).removeDuplicates(chapter1) shouldContainExactly
            listOf(chapter1, volume, chapter2)
    }

    private fun chapter(id: Long, number: Double, scanlator: String? = null): Chapter {
        return Chapter.create().copy(id = id, chapterNumber = number, scanlator = scanlator)
    }
}
