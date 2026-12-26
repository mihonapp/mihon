package eu.kanade.domain.chapter.interactor

import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZoneContext
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.chapter.interactor.ShouldUpdateDbChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterRemoteUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga

class SyncChaptersWithSourceTest {

    private val manga = Manga.create().copy(id = 1, title = "Series")
    private val source = mockk<Source> { every { id } returns 1L }

    @Test
    fun `adds new chapters, updates changed ones, and removes deleted ones`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/1", name = "Chapter 1", number = "1", sourceOrder = 0),
                storedChapter(id = 2, url = "/2", name = "Chapter 2", number = "2", sourceOrder = 1),
                storedChapter(id = 3, url = "/3", name = "Chapter 3", number = "3", sourceOrder = 2),
            ),
            remote = listOf(
                remoteChapter(url = "/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "/2", name = "Chapter 2 (Fixed)", number = "2"),
                remoteChapter(url = "/4", name = "Chapter 4", number = "4"),
            ),
        )

        result.removedIds shouldBe listOf(3L)
        result.added.map { it.url } shouldBe listOf("/4")
        result.updated.map { it.id to it.name } shouldBe listOf(2L to "Chapter 2 (Fixed)")
    }

    @Test
    fun `updates chapter URL in place and renames the download`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "https://old.example/1", name = "Chapter 1", number = "1"),
            ),
            remote = listOf(
                remoteChapter(url = "https://new.example/1", name = "Chapter 1", number = "1"),
            ),
            downloadedUrls = setOf("https://old.example/1"),
        )

        result.removedIds shouldBe emptyList()
        result.added shouldBe emptyList()
        result.updated.map { it.id to it.url } shouldBe listOf(1L to "https://new.example/1")
        result.renamedDownloads shouldBe listOf("https://old.example/1" to "https://new.example/1")
    }

    @Test
    fun `does not match when multiple missing chapters have the same metadata`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/old-a", name = "Chapter 1", number = "1"),
                storedChapter(id = 2, url = "/old-b", name = "Chapter 1", number = "1"),
            ),
            remote = listOf(
                remoteChapter(url = "/new", name = "Chapter 1", number = "1"),
            ),
        )

        result.removedIds shouldBe listOf(1L, 2L)
        result.added.map { it.url } shouldBe listOf("/new")
        result.updated shouldBe emptyList()
    }

    @Test
    fun `does not match when multiple incoming chapters have the same metadata`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/old", name = "Chapter 1", number = "1"),
            ),
            remote = listOf(
                remoteChapter(url = "/new-a", name = "Chapter 1", number = "1"),
                remoteChapter(url = "/new-b", name = "Chapter 1", number = "1"),
            ),
        )

        result.removedIds shouldBe listOf(1L)
        result.added.map { it.url } shouldBe listOf("/new-a", "/new-b")
        result.updated shouldBe emptyList()
    }

    @Test
    fun `does not match when metadata isn't identical`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/old-name", name = "Chapter 1", number = "1"),
                storedChapter(id = 2, url = "/old-number", name = "Chapter 2", number = "2"),
                storedChapter(id = 3, url = "/old-volume", name = "Chapter 3", number = "3", volume = "1"),
                storedChapter(id = 4, url = "/old-group", name = "Chapter 4", number = "4", scanlator = "Old"),
                storedChapter(id = 5, url = "/old-lang", name = "Chapter 5", number = "5", language = "en"),
            ),
            remote = listOf(
                remoteChapter(url = "/new-name", name = "Chapter 1 (Revised)", number = "1"),
                remoteChapter(url = "/new-number", name = "Chapter 2", number = "2.5"),
                remoteChapter(url = "/new-volume", name = "Chapter 3", number = "3", volume = "2"),
                remoteChapter(url = "/new-group", name = "Chapter 4", number = "4", scanlator = "New"),
                remoteChapter(url = "/new-lang", name = "Chapter 5", number = "5", language = "es"),
            ),
        )

        result.removedIds shouldBe listOf(1L, 2L, 3L, 4L, 5L)
        result.added.map { it.url } shouldBe
            listOf("/new-name", "/new-number", "/new-volume", "/new-group", "/new-lang")
        result.updated shouldBe emptyList()
    }

    @Test
    fun `matches unnumbered chapters only when unchanged neighbors stay the same`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/old-prologue", name = "Prologue", number = null, sourceOrder = 0),
                storedChapter(id = 2, url = "/1", name = "Chapter 1", number = "1", sourceOrder = 1),
                storedChapter(id = 3, url = "/old-omake", name = "Omake", number = null, sourceOrder = 2),
                storedChapter(id = 4, url = "/2", name = "Chapter 2", number = "2", sourceOrder = 3),
                storedChapter(id = 5, url = "/old-extra", name = "Extra", number = null, sourceOrder = 4),
                storedChapter(id = 6, url = "/3", name = "Chapter 3", number = "3", sourceOrder = 5),
                storedChapter(id = 7, url = "/old-epilogue", name = "Epilogue", number = null, sourceOrder = 6),
            ),
            remote = listOf(
                remoteChapter(url = "/new-prologue", name = "Prologue", number = null),
                remoteChapter(url = "/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "/new-omake", name = "Omake", number = null),
                remoteChapter(url = "/2", name = "Chapter 2", number = "2"),
                remoteChapter(url = "/3", name = "Chapter 3", number = "3"),
                remoteChapter(url = "/new-extra", name = "Extra", number = null),
                remoteChapter(url = "/new-epilogue", name = "Epilogue", number = null),
                remoteChapter(url = "/4", name = "Chapter 4", number = "4"),
            ),
        )

        result.removedIds shouldBe listOf(5L)
        result.added.map { it.url } shouldBe listOf("/new-extra", "/4")
        result.updated.find { it.id == 1L }?.url shouldBe "/new-prologue"
        result.updated.find { it.id == 3L }?.url shouldBe "/new-omake"
        result.updated.find { it.id == 7L }?.url shouldBe "/new-epilogue"
    }

    @Test
    fun `matches unnumbered chapters when every URL changes`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "https://old.example/1", name = "Chapter 1", number = "1", sourceOrder = 0),
                storedChapter(
                    id = 2,
                    url = "https://old.example/extra",
                    name = "Extra",
                    number = null,
                    sourceOrder = 1,
                ),
                storedChapter(id = 3, url = "https://old.example/2", name = "Chapter 2", number = "2", sourceOrder = 2),
            ),
            remote = listOf(
                remoteChapter(url = "https://new.example/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "https://new.example/extra", name = "Extra", number = null),
                remoteChapter(url = "https://new.example/2", name = "Chapter 2", number = "2"),
            ),
        )

        result.removedIds shouldBe emptyList()
        result.added shouldBe emptyList()
        result.updated.map { it.id to it.url } shouldBe listOf(
            1L to "https://new.example/1",
            2L to "https://new.example/extra",
            3L to "https://new.example/2",
        )
    }

    private suspend fun runSync(
        stored: List<Chapter>,
        remote: List<SChapter>,
        downloadedUrls: Set<String> = emptySet(),
    ): SyncResult {
        var removedIds: List<Long> = emptyList()
        var added: List<Chapter> = emptyList()
        var updated: List<ChapterRemoteUpdate> = emptyList()
        val renamedDownloads = mutableListOf<Pair<String, String>>()

        val repository = mockk<ChapterRepository> {
            coEvery { getChapterByMangaId(manga.id) } returns stored
            coEvery { updateFromRemote(any(), any(), any()) } answers {
                removedIds = firstArg()
                added = secondArg()
                updated = thirdArg()
                emptyList()
            }
        }
        val downloads = mockk<DownloadManager> {
            every { getQueuedDownloadOrNull(any()) } returns null
            every { isChapterDownloaded(any(), any(), any(), any(), any()) } answers {
                thirdArg<String>() in downloadedUrls
            }
            coEvery { renameChapter(source, manga, any(), any()) } answers {
                renamedDownloads += thirdArg<Chapter>().url to arg<Chapter>(3).url
            }
        }
        val provider = mockk<DownloadProvider>(relaxed = true) {
            every { isChapterDirNameChanged(any(), any()) } answers {
                firstArg<Chapter>().url != secondArg<Chapter>().url
            }
        }
        val sync = SyncChaptersWithSource(
            downloadManager = downloads,
            downloadProvider = provider,
            chapterRepository = repository,
            shouldUpdateDbChapter = ShouldUpdateDbChapter(),
            updateManga = mockk(relaxed = true),
            getExcludedScanlators = mockk { coEvery { await(any()) } returns emptySet() },
            libraryPreferences = LibraryPreferences(InMemoryPreferenceStore()),
            timeZoneContext = TimeZoneContext.System,
        )

        val newChapters = sync.await(remote, manga, source)
        newChapters shouldBe emptyList()

        return SyncResult(
            removedIds = removedIds,
            added = added,
            updated = updated,
            renamedDownloads = renamedDownloads,
        )
    }

    private fun storedChapter(
        id: Long,
        url: String,
        name: String,
        number: String?,
        volume: String? = null,
        scanlator: String = "Group",
        language: String? = null,
        sourceOrder: Long = 0,
    ) = Chapter.create().copy(
        id = id,
        mangaId = manga.id,
        url = url,
        name = name,
        number = number,
        volume = volume,
        scanlators = listOf(scanlator),
        language = language,
        sourceOrder = sourceOrder,
    )

    private fun remoteChapter(
        url: String,
        name: String,
        number: String?,
        volume: String? = null,
        scanlator: String = "Group",
        language: String? = null,
    ) = SChapter.create().apply {
        this.url = url
        this.name = name
        this.number = number
        this.volume = volume
        this.scanlators = listOf(scanlator)
        this.language = language
    }

    private data class SyncResult(
        val removedIds: List<Long>,
        val added: List<Chapter>,
        val updated: List<ChapterRemoteUpdate>,
        val renamedDownloads: List<Pair<String, String>>,
    )
}
