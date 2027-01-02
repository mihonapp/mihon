package eu.kanade.domain.chapter.interactor

import eu.kanade.domain.ui.model.ChapterThumbnailMode
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.manga.ChapterList
import eu.kanade.tachiyomi.ui.manga.MangaViewModel
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga

class ClearRemovedChaptersTest {

    private val manga = Manga.create().copy(id = 1)
    private val source = mockk<Source>()

    @Test
    fun `clear ignores bookmarks, downloads, and filtered chapters`() {
        val state = stateWith(
            chapterItem(id = 1, removed = false),
            chapterItem(id = 2, removed = true),
            chapterItem(id = 3, removed = true, bookmark = true),
            chapterItem(id = 4, removed = true, downloadState = Download.State.DOWNLOADED),
            chapterItem(id = 5, removed = true, read = true),
        )

        state.clearableChapters.map { it.id } shouldBe listOf(2L, 5L)

        val removedUnread = state.copy(
            manga = manga.copy(chapterFlags = Manga.CHAPTER_SHOW_REMOVED or Manga.CHAPTER_SHOW_UNREAD),
        )
        removedUnread.clearableChapters.map { it.id } shouldBe listOf(2L)

        val notRemoved = state.copy(
            manga = manga.copy(chapterFlags = Manga.CHAPTER_SHOW_NOT_REMOVED),
        )
        notRemoved.clearableChapters shouldBe emptyList()
    }

    @Test
    fun `keeps chapters found on disk when clearing`() = runTest {
        val repository = mockk<ChapterRepository>(relaxUnitFun = true)
        val provider = mockk<DownloadProvider>()
        val chapters = listOf(
            Chapter.create().copy(id = 1, mangaId = manga.id, removed = true),
            Chapter.create().copy(id = 2, mangaId = manga.id, removed = true),
        )
        coEvery { provider.findDownloadedChapterIds(chapters, manga, source) } returns setOf(1L)

        ClearRemovedChapters(repository, provider).await(manga, source, chapters)

        coVerify(exactly = 1) { repository.clearRemoved(manga.id, listOf(2L)) }
    }

    private fun stateWith(vararg items: ChapterList.Item) = MangaViewModel.State.Success(
        manga = manga,
        source = source,
        sourceName = "Source",
        isFromSource = false,
        chapters = items.toList(),
        availableScanlators = emptySet(),
        excludedScanlators = emptySet(),
        availableLanguages = emptySet(),
        includedLanguages = emptySet(),
        chapterThumbnailMode = ChapterThumbnailMode.NEVER,
    )

    private fun chapterItem(
        id: Long,
        removed: Boolean,
        read: Boolean = false,
        bookmark: Boolean = false,
        downloadState: Download.State = Download.State.NOT_DOWNLOADED,
    ) = ChapterList.Item(
        chapter = Chapter.create().copy(
            id = id,
            mangaId = manga.id,
            removed = removed,
            read = read,
            bookmark = bookmark,
        ),
        downloadState = downloadState,
    )
}
