package mihon.domain.track.interactor

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.track.model.Track

@Execution(ExecutionMode.CONCURRENT)
class MarkChaptersReadFromTrackTest {

    private val mangaId = 1L

    @Test
    fun `marks unread numbered chapters up to the last read chapter as read`() = runTest {
        val chapters = listOf(
            chapter(id = 1, number = 1.0),
            chapter(id = 2, number = 2.0),
            chapter(id = 3, number = 2.5),
            chapter(id = 4, number = 3.0),
        )

        markedReadIds(chapters, lastChapterRead = 2.5) shouldContainExactlyInAnyOrder listOf(1L, 2L, 3L)
    }

    @Test
    fun `skips chapters after the last read chapter`() = runTest {
        val chapters = listOf(
            chapter(id = 1, number = 5.0),
            chapter(id = 2, number = 5.5),
            chapter(id = 3, number = 6.0),
        )

        markedReadIds(chapters, lastChapterRead = 5.0) shouldContainExactlyInAnyOrder listOf(1L)
    }

    @Test
    fun `skips chapters that are already read`() = runTest {
        val chapters = listOf(
            chapter(id = 1, number = 1.0, read = true),
            chapter(id = 2, number = 2.0),
            chapter(id = 3, number = 3.0, read = true),
        )

        markedReadIds(chapters, lastChapterRead = 3.0) shouldContainExactlyInAnyOrder listOf(2L)
    }

    @Test
    fun `skips unnumbered chapters`() = runTest {
        val chapters = listOf(
            chapter(id = 1, number = -1.0),
            chapter(id = 2, number = 0.0),
            chapter(id = 3, number = 1.0),
        )

        markedReadIds(chapters, lastChapterRead = 1.0) shouldContainExactlyInAnyOrder listOf(3L)
    }

    @Test
    fun `writes all chapters in a single batch`() = runTest {
        val getChaptersByMangaId = mockk<GetChaptersByMangaId>()
        val updateChapter = mockk<UpdateChapter>(relaxed = true)
        val chapters = (1..10).map { chapter(id = it.toLong(), number = it.toDouble()) }
        coEvery { getChaptersByMangaId.await(mangaId) } returns chapters

        MarkChaptersReadFromTrack(getChaptersByMangaId, updateChapter).await(track(lastChapterRead = 10.0))

        coVerify(exactly = 1) { updateChapter.awaitAll(any()) }
        coVerify(exactly = 0) { updateChapter.await(any()) }
    }

    @Test
    fun `does nothing when the tracker reports no progress`() = runTest {
        val getChaptersByMangaId = mockk<GetChaptersByMangaId>()
        val updateChapter = mockk<UpdateChapter>(relaxed = true)

        MarkChaptersReadFromTrack(getChaptersByMangaId, updateChapter).await(track(lastChapterRead = 0.0))

        coVerify(exactly = 0) { getChaptersByMangaId.await(any(), any()) }
        coVerify(exactly = 0) { updateChapter.awaitAll(any()) }
    }

    @Test
    fun `does not write when every matching chapter is already read`() = runTest {
        val getChaptersByMangaId = mockk<GetChaptersByMangaId>()
        val updateChapter = mockk<UpdateChapter>(relaxed = true)
        coEvery { getChaptersByMangaId.await(mangaId) } returns listOf(
            chapter(id = 1, number = 1.0, read = true),
            chapter(id = 2, number = 2.0),
        )

        MarkChaptersReadFromTrack(getChaptersByMangaId, updateChapter).await(track(lastChapterRead = 1.0))

        coVerify(exactly = 0) { updateChapter.awaitAll(any()) }
    }

    private suspend fun markedReadIds(chapters: List<Chapter>, lastChapterRead: Double): List<Long> {
        val getChaptersByMangaId = mockk<GetChaptersByMangaId>()
        val updateChapter = mockk<UpdateChapter>()
        val chapterUpdates = slot<List<ChapterUpdate>>()
        coEvery { getChaptersByMangaId.await(mangaId) } returns chapters
        coEvery { updateChapter.awaitAll(capture(chapterUpdates)) } returns Unit

        MarkChaptersReadFromTrack(getChaptersByMangaId, updateChapter).await(track(lastChapterRead))

        chapterUpdates.captured.forEach { it.read shouldBe true }
        return chapterUpdates.captured.map { it.id }
    }

    private fun chapter(id: Long, number: Double, read: Boolean = false) = Chapter.create().copy(
        id = id,
        mangaId = mangaId,
        chapterNumber = number,
        read = read,
    )

    private fun track(lastChapterRead: Double) = Track(
        id = 1,
        mangaId = mangaId,
        trackerId = 1,
        remoteId = 1,
        libraryId = null,
        title = "",
        lastChapterRead = lastChapterRead,
        totalChapters = 0,
        status = 0,
        score = 0.0,
        remoteUrl = "",
        startDate = null,
        finishDate = null,
        private = false,
    )
}
