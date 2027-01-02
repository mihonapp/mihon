package eu.kanade.domain.chapter.interactor

import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.chapter.interactor.ShouldUpdateDbChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterRemoteUpdate
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class SyncChaptersWithSourceTest {

    private val now = Instant.parse("2026-12-29T12:00:00Z")
    private val manga = Manga.create().copy(id = 1, source = 2, title = "Entry")
    private val source = mockk<Source> { every { id } returns manga.source }
    private val updates = slot<List<ChapterRemoteUpdate>>()

    @BeforeEach
    fun setUp() {
        mockkObject(Clock.System)
        every { Clock.System.now() } returns now
    }

    @AfterEach
    fun tearDown() = unmockkObject(Clock.System)

    @ParameterizedTest
    @CsvSource("OPEN, true", "UNLOCKED, true", "WAIT_OVER, true", "LOCKED, false", "WAITING, false")
    fun `an added chapter is new if it can be read`(access: Access, isNew: Boolean) = runTest {
        val known = chapter(number = 1)

        sync(stored = listOf(known), fetched = listOf(chapter(number = 2, access), known)).any() shouldBe isNew
    }

    @ParameterizedTest
    @CsvSource(
        "LOCKED, OPEN, true",
        "WAIT_OVER, OPEN, true",
        "WAIT_OVER, WAIT_OVER, true",
        "LOCKED, UNLOCKED, false",
        "UNLOCKED, OPEN, false",
        "LOCKED, WAITING, false",
        "OPEN, OPEN, false",
    )
    fun `a known chapter is new once it opens, but not when the user unlocks it`(
        before: Access,
        after: Access,
        isNew: Boolean,
    ) = runTest {
        sync(stored = listOf(chapter(1, before)), fetched = listOf(chapter(1, after))).any() shouldBe isNew
    }

    @Test
    fun `a chapter that opened moves to the top of the updates`() = runTest {
        val _ = sync(stored = listOf(chapter(1, Access.LOCKED)), fetched = listOf(chapter(1, Access.OPEN)))

        updates.captured.single().dateFetch shouldBe now
    }

    @Test
    fun `a chapter that opened is new only once`() = runTest {
        val announced = chapter(1, Access.WAIT_OVER).copy(dateFetch = now)

        sync(stored = listOf(announced), fetched = listOf(chapter(1, Access.OPEN))) shouldBe emptyList()
    }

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
    fun `matches uniquely named unnumbered chapters across URL changes`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "https://old.example/prologue", name = "Prologue", number = null),
                storedChapter(id = 2, url = "https://old.example/1", name = "Chapter 1", number = "1"),
                storedChapter(id = 3, url = "https://old.example/extra-a", name = "Extra", number = null),
                storedChapter(id = 4, url = "https://old.example/extra-b", name = "Extra", number = null),
            ),
            remote = listOf(
                remoteChapter(url = "https://new.example/prologue", name = "Prologue", number = null),
                remoteChapter(url = "https://new.example/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "https://new.example/extra-a", name = "Extra", number = null),
                remoteChapter(url = "https://new.example/extra-b", name = "Extra", number = null),
            ),
        )

        result.removedIds shouldBe listOf(3L, 4L)
        result.added.map { it.url } shouldBe listOf("https://new.example/extra-a", "https://new.example/extra-b")
        result.updated.map { it.id to it.url } shouldBe listOf(
            1L to "https://new.example/prologue",
            2L to "https://new.example/1",
        )
    }

    private suspend fun sync(stored: List<Chapter>, fetched: List<Chapter>): List<Chapter> {
        val chapterRepository = mockk<ChapterRepository> {
            coEvery { getChapterByMangaId(manga.id) } returns stored
            coEvery { updateFromRemote(any(), any(), capture(updates)) } answers { secondArg() }
        }
        val downloadProvider = mockk<DownloadProvider> {
            every { isChapterDirNameChanged(any(), any()) } returns false
        }
        return SyncChaptersWithSource(
            downloadManager = mockk(),
            downloadProvider = downloadProvider,
            chapterRepository = chapterRepository,
            shouldUpdateDbChapter = ShouldUpdateDbChapter(),
            updateManga = mockk(relaxed = true),
            getExcludedScanlators = mockk { coEvery { await(manga.id) } returns emptySet() },
            getIncludedLanguages = mockk { coEvery { await(manga.id) } returns emptySet() },
            libraryPreferences = LibraryPreferences(InMemoryPreferenceStore()),
        ).await(fetched.map { it.toSChapter() }, manga, source)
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
            getIncludedLanguages = mockk { coEvery { await(any()) } returns emptySet() },
            libraryPreferences = LibraryPreferences(InMemoryPreferenceStore()),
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

    private fun chapter(number: Int, access: Access = Access.OPEN) = Chapter.create().copy(
        id = number.toLong(),
        mangaId = manga.id,
        url = "/$number",
        name = "Chapter $number",
        number = MangaOrdinal.parse("$number"),
        volume = null,
        dateUpload = now - 9.days,
        dateFetch = now - 7.days,
        contentAccess = when (access) {
            Access.OPEN -> ContentAccess.Open
            Access.UNLOCKED -> ContentAccess.Unlocked
            Access.LOCKED -> ContentAccess.Locked
            Access.WAITING -> ContentAccess.Scheduled(now + 1.hours)
            Access.WAIT_OVER -> ContentAccess.Scheduled(now - 1.hours)
        },
    )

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
        number = number?.let(MangaOrdinal::parse),
        volume = volume?.let(MangaOrdinal::parse),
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

    enum class Access { OPEN, UNLOCKED, LOCKED, WAITING, WAIT_OVER }

    private data class SyncResult(
        val removedIds: List<Long>,
        val added: List<Chapter>,
        val updated: List<ChapterRemoteUpdate>,
        val renamedDownloads: List<Pair<String, String>>,
    )
}
