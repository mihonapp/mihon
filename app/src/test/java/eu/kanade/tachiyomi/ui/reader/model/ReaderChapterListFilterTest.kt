package eu.kanade.tachiyomi.ui.reader.model

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ReaderChapterListFilterTest {
    private val chapters = listOf(
        chapter(id = 1),
        chapter(id = 2, read = true),
        chapter(id = 3, bookmark = true),
        chapter(id = 4, read = true, bookmark = true),
    )

    @Test
    fun `no filter keeps every chapter`() {
        chapters.applyChapterListFilter(ReaderChapterListFilter(), isDownloaded = { false }) shouldContainExactly
            chapters
    }

    @Test
    fun `unread only hides read chapters`() {
        chapters.applyChapterListFilter(
            ReaderChapterListFilter(unreadOnly = true),
            isDownloaded = { false },
        ) shouldContainExactly listOf(chapters[0], chapters[2])
    }

    @Test
    fun `bookmarked only keeps bookmarked chapters`() {
        chapters.applyChapterListFilter(
            ReaderChapterListFilter(bookmarkedOnly = true),
            isDownloaded = { false },
        ) shouldContainExactly listOf(chapters[2], chapters[3])
    }

    @Test
    fun `downloaded only uses the download predicate`() {
        chapters.applyChapterListFilter(
            ReaderChapterListFilter(downloadedOnly = true),
            isDownloaded = { it.id == 2L },
        ) shouldContainExactly listOf(chapters[1])
    }

    @Test
    fun `filters combine`() {
        chapters.applyChapterListFilter(
            ReaderChapterListFilter(unreadOnly = true, bookmarkedOnly = true),
            isDownloaded = { false },
        ) shouldContainExactly listOf(chapters[2])
    }

    @Test
    fun `filters can hide every chapter`() {
        chapters.applyChapterListFilter(
            ReaderChapterListFilter(unreadOnly = true, bookmarkedOnly = true, downloadedOnly = true),
            isDownloaded = { false },
        ).shouldBeEmpty()
    }

    private fun chapter(
        id: Long,
        read: Boolean = false,
        bookmark: Boolean = false,
    ) = Chapter.create().copy(
        id = id,
        read = read,
        bookmark = bookmark,
    )
}
