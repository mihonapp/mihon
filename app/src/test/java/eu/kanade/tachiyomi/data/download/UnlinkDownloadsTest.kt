package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.online.HttpSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import mihon.domain.source.model.withAssignedSource
import mihon.domain.source.model.withStorageSources
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

class UnlinkDownloadsTest {
    @Test
    fun `unlink removes only the affected title and provider from queue storage and cache`() = runTest {
        val manga = Manga.create().copy(
            id = 8,
            source = 1,
            memo = JsonObject(emptyMap()).withStorageSources(setOf(1, 2)),
        )
        val keep = Chapter.create().copy(id = 4, mangaId = manga.id)
        val remove = keep.copy(id = 5, memo = keep.memo.withAssignedSource(2))
        val owner = manga.copy(source = 2)
        val source = mockk<HttpSource> { every { id } returns 2 }
        val provider = mockk<DownloadProvider>()
        val cache = mockk<DownloadCache>(relaxed = true)
        val getManga = mockk<GetManga>()
        val sources = mockk<SourceManager>()
        val downloader = mockk<Downloader>(relaxed = true)
        val file = mockk<UniFile> { every { delete() } returns true }
        val other = Download(source, manga.copy(id = 9), remove.copy(id = 6, mangaId = 9))
        every { downloader.queueState } returns MutableStateFlow(listOf(Download(source, manga, remove), other))
        coEvery { getManga.await(manga.id) } returns manga
        coEvery { sources.getOrStub(2) } returns source
        coEvery { provider.findChapterDirs(listOf(remove), owner, source) } returns (null to listOf(file))
        val manager = DownloadManager(
            mockk(), provider, cache, mockk(), getManga, mockk(), sources, mockk(), downloader, mockk(),
        )

        manager.removeUnlinkedDownloads(manga, listOf(keep, remove), setOf(1))

        coVerify(exactly = 1) { downloader.dequeueAndAwait(listOf(remove)) }
        verify(exactly = 1) { file.delete() }
        coVerify(exactly = 1) { cache.removeChapters(listOf(remove), owner) }
    }
}
