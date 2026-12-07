package mihon.desktop.ui.manga

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ChapterScrollMemoryTest {

    private fun chapter(
        id: Long,
        read: Boolean = false,
        lastPageRead: Int = 0,
    ): Chapter = Chapter.create().copy(
        id = id,
        mangaId = 1L,
        url = "/ch/$id",
        name = "Capítulo $id",
        read = read,
        lastPageRead = lastPageRead,
    )

    @Test
    fun `prefers persisted last clicked chapter when present`() {
        val chapters = listOf(chapter(300), chapter(200, read = true), chapter(100, lastPageRead = 5))
        resolveScrollTargetChapterId(chapters, lastClickedChapterId = 200L) shouldBe 200L
    }

    @Test
    fun `falls back to in-progress unread chapter then read chapter`() {
        val withProgress = listOf(chapter(300), chapter(200, lastPageRead = 8), chapter(100, read = true))
        resolveScrollTargetChapterId(withProgress, lastClickedChapterId = -1L) shouldBe 200L

        val onlyRead = listOf(chapter(300), chapter(200, read = true), chapter(100, read = true))
        resolveScrollTargetChapterId(onlyRead, lastClickedChapterId = 999L) shouldBe 200L

        val noneRead = listOf(chapter(300), chapter(200))
        resolveScrollTargetChapterId(noneRead, lastClickedChapterId = -1L) shouldBe null
    }

    @Test
    fun `computes LazyColumn scroll index with one row of context above target`() {
        computeLazyColumnScrollIndex(headerItemCount = 4, chapterIndex = 0) shouldBe 3
        computeLazyColumnScrollIndex(headerItemCount = 4, chapterIndex = 50) shouldBe 53
        computeLazyColumnScrollIndex(headerItemCount = 0, chapterIndex = 0) shouldBe 0
    }
}
