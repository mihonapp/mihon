package eu.kanade.domain.chapter.interactor

import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import io.kotest.assertions.throwables.shouldThrow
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
import tachiyomi.domain.chapter.model.ChapterRemoval
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.chapter.model.NoChaptersException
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
    fun `adds new chapters, updates changed ones, and marks deleted ones as removed`() = runTest {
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

        result.removed shouldBe listOf(ChapterRemoval(id = 3, sourceOrder = 2))
        result.added.map { it.url } shouldBe listOf("/4")
        result.updated.map { it.id to it.name } shouldBe listOf(2L to "Chapter 2 (Fixed)")
    }

    @Test
    fun `leaves already removed chapters untouched`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/1", name = "Chapter 1", number = "1", sourceOrder = 0),
                storedChapter(id = 2, url = "/old", name = "Chapter 2", number = "2", sourceOrder = 1, removed = true),
            ),
            remote = listOf(
                remoteChapter(url = "/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "/new", name = "Chapter 2", number = "2"),
            ),
        )

        result.removed shouldBe emptyList()
        result.added.map { it.url } shouldBe listOf("/new")
        result.updated shouldBe emptyList()
    }

    @Test
    fun `keeps removed chapters with their surviving neighbor when the source reorders`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/1", name = "Chapter 1", number = "1", sourceOrder = 0),
                storedChapter(id = 2, url = "/2", name = "Chapter 2", number = "2", sourceOrder = 1),
                storedChapter(id = 3, url = "/extra", name = "Extra", number = null, sourceOrder = 2, removed = true),
                storedChapter(id = 4, url = "/3", name = "Chapter 3", number = "3", sourceOrder = 3),
                storedChapter(id = 5, url = "/4", name = "Chapter 4", number = "4", sourceOrder = 4),
                storedChapter(id = 6, url = "/5", name = "Chapter 5", number = "5", sourceOrder = 5),
            ),
            remote = listOf(
                remoteChapter(url = "/4", name = "Chapter 4", number = "4"),
                remoteChapter(url = "/3", name = "Chapter 3", number = "3"),
                remoteChapter(url = "/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "/6", name = "Chapter 6", number = "6"),
            ),
        )

        result.removed shouldBe listOf(
            ChapterRemoval(id = 6, sourceOrder = 1),
            ChapterRemoval(id = 2, sourceOrder = 2),
            ChapterRemoval(id = 3, sourceOrder = 3),
        )
        result.added.single().sourceOrder shouldBe 6L
        result.updated.associate { it.id to it.sourceOrder } shouldBe mapOf(
            5L to 0L,
            4L to 4L,
            1L to 5L,
        )
    }

    @Test
    fun `leaves an already removed chapter between unchanged neighbors on repeated refresh`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/1", name = "Chapter 1", number = "1", sourceOrder = 0),
                storedChapter(id = 2, url = "/2", name = "Chapter 2", number = "2", sourceOrder = 1, removed = true),
                storedChapter(id = 3, url = "/3", name = "Chapter 3", number = "3", sourceOrder = 2),
            ),
            remote = listOf(
                remoteChapter(url = "/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "/3", name = "Chapter 3", number = "3"),
            ),
        )

        result.removed shouldBe emptyList()
        result.added shouldBe emptyList()
        result.updated shouldBe emptyList()
    }

    @Test
    fun `restores a removed chapter when its URL returns`() = runTest {
        val result = runSync(
            stored = listOf(
                storedChapter(id = 1, url = "/1", name = "Chapter 1", number = "1", sourceOrder = 0, removed = true),
                storedChapter(id = 2, url = "/2", name = "Chapter 2", number = "2", sourceOrder = 1, removed = true),
            ),
            remote = listOf(
                remoteChapter(url = "/1", name = "Chapter 1", number = "1"),
                remoteChapter(url = "/2", name = "Chapter 2 (Revised)", number = "2"),
            ),
        )

        result.removed shouldBe emptyList()
        result.added shouldBe emptyList()
        result.updated.map { it.id to it.name } shouldBe listOf(
            1L to "Chapter 1",
            2L to "Chapter 2 (Revised)",
        )
    }

    @Test
    fun `throws and leaves stored chapters untouched when the source returns no chapters`() = runTest {
        shouldThrow<NoChaptersException> {
            runSync(
                stored = listOf(storedChapter(id = 1, url = "/1", name = "Chapter 1", number = "1")),
                remote = emptyList(),
            )
        }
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
    ): SyncResult {
        var removed: List<ChapterRemoval> = emptyList()
        var added: List<Chapter> = emptyList()
        var updated: List<ChapterRemoteUpdate> = emptyList()

        val repository = mockk<ChapterRepository> {
            coEvery { getChapterByMangaId(manga.id) } returns stored
            if (remote.isNotEmpty()) {
                coEvery { updateFromRemote(any(), any(), any()) } answers {
                    removed = firstArg()
                    added = secondArg()
                    updated = thirdArg()
                    emptyList()
                }
            }
        }
        val downloads = mockk<DownloadManager> {
            every { getQueuedDownloadOrNull(any()) } returns null
            every { isChapterDownloaded(any(), any(), any(), any(), any()) } returns false
        }
        val provider = mockk<DownloadProvider>(relaxed = true) {
            every { isChapterDirNameChanged(any(), any()) } returns false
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
            removed = removed,
            added = added,
            updated = updated,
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
        removed: Boolean = false,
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
        removed = removed,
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
        val removed: List<ChapterRemoval>,
        val added: List<Chapter>,
        val updated: List<ChapterRemoteUpdate>,
    )
}
