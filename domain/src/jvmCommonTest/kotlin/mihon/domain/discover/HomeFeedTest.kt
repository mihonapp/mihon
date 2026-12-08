package mihon.domain.discover

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class HomeFeedTest {

    /** Sources list the newest chapter first, so a higher [sourceOrder] is an earlier chapter. */
    private fun chapter(
        id: Long,
        sourceOrder: Long,
        read: Boolean = false,
    ): Chapter = Chapter.create().copy(id = id, mangaId = 1L, sourceOrder = sourceOrder, read = read)

    private fun item(mangaId: Long, title: String = "Manga $mangaId") = HomeItem(mangaId, title, null)

    @Test
    fun `shows recently read first and then the rest of the library without repeats`() {
        val feed = mergeHomeItems(
            recentlyRead = listOf(item(2), item(5)),
            library = listOf(item(1), item(2), item(3)),
            limit = 10,
        )

        feed.map { it.mangaId } shouldBe listOf(2L, 5L, 1L, 3L)
    }

    @Test
    fun `limits how many items are shown`() {
        val feed = mergeHomeItems(listOf(item(1)), listOf(item(2), item(3)), limit = 2)

        feed.map { it.mangaId } shouldBe listOf(1L, 2L)
    }

    @Test
    fun `resumes the last opened chapter while it is unread`() {
        val chapters = listOf(chapter(3, sourceOrder = 0), chapter(2, sourceOrder = 1), chapter(1, sourceOrder = 2))

        resolveResumeChapter(chapters, lastOpenedId = 2L)?.id shouldBe 2L
    }

    @Test
    fun `moves to the next unread chapter once the last one is finished`() {
        val chapters = listOf(
            chapter(3, sourceOrder = 0),
            chapter(2, sourceOrder = 1, read = true),
            chapter(1, sourceOrder = 2, read = true),
        )

        resolveResumeChapter(chapters, lastOpenedId = 2L)?.id shouldBe 3L
    }

    @Test
    fun `stays on the last opened chapter when nothing is left to read`() {
        val chapters = listOf(chapter(2, sourceOrder = 0, read = true), chapter(1, sourceOrder = 1, read = true))

        resolveResumeChapter(chapters, lastOpenedId = 2L)?.id shouldBe 2L
    }

    @Test
    fun `starts a new manga at its earliest unread chapter`() {
        val chapters = listOf(chapter(2, sourceOrder = 0), chapter(1, sourceOrder = 1))

        resolveResumeChapter(chapters, lastOpenedId = null)?.id shouldBe 1L
    }

    @Test
    fun `has nothing to resume without chapters`() {
        resolveResumeChapter(emptyList(), lastOpenedId = 7L) shouldBe null
    }
}
