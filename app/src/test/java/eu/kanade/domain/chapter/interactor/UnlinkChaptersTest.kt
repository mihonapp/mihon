package eu.kanade.domain.chapter.interactor

import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.collections.shouldBeEmpty
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import mihon.domain.source.model.ChapterOrigin
import mihon.domain.source.model.assignedSourceId
import mihon.domain.source.model.withAssignedSource
import mihon.domain.source.model.withChapterOrigins
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.ShouldUpdateDbChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga

class UnlinkChaptersTest {
    private fun remote(source: Long, number: Int) = SChapter.create().apply {
        url = "/$source/$number"
        name = "Chapter $number"
        this.number = number.toString()
        memo = memo.withChapterOrigins(listOf(ChapterOrigin.from(source, this))).withAssignedSource(source)
    }

    @Test
    fun `unlink resets the saved page only for chapters from the removed provider`() = runTest {
        val manga = Manga.create().copy(id = 7, source = 1, title = "Title")
        val existing = listOf(remote(2, 1), remote(1, 2)).mapIndexed { index, chapter ->
            Chapter.create().copy(
                id = index + 10L,
                mangaId = manga.id,
                url = chapter.url,
                name = chapter.name,
                number = chapter.number,
                memo = chapter.memo,
                lastPageRead = 5,
                bookmark = true,
            )
        }
        val downloads = mockk<DownloadManager>(relaxed = true)
        every { downloads.queueState } returns MutableStateFlow(emptyList())
        every { downloads.getDownloadedChapterIds(any(), any()) } returns emptySet()
        val repository = mockk<ChapterRepository>(relaxed = true)
        coEvery { repository.getChapterByMangaId(manga.id) } returns existing
        coEvery { repository.updateFromRemote(any(), any(), any()) } returns emptyList()
        val preferences = mockk<LibraryPreferences>()
        every { preferences.markDuplicateReadChapterAsRead.get() } returns emptySet()
        val sync = SyncChaptersWithSource(
            downloads,
            mockk(relaxed = true),
            repository,
            ShouldUpdateDbChapter(),
            mockk(relaxed = true),
            mockk(relaxed = true),
            preferences,
        )

        sync.await(listOf(remote(1, 2), remote(1, 1)), manga, mockk()).shouldBeEmpty()

        coVerify {
            val _ = repository.updateFromRemote(
                emptyList(),
                emptyList(),
                match { updates ->
                    updates.any { it.id == 10L && it.memo.assignedSourceId() == 1L }
                },
            )
            repository.updateAll(
                match { updates ->
                    updates.size == 1 && updates.single().id == 10L && updates.single().lastPageRead == 0
                },
            )
        }
    }
}
