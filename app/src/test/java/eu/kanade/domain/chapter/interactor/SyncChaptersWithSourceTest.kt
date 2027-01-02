package eu.kanade.domain.chapter.interactor

import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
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

    private suspend fun sync(stored: List<Chapter>, fetched: List<Chapter>): List<Chapter> {
        val chapterRepository = mockk<ChapterRepository> {
            coEvery { getChapterByMangaId(manga.id) } returns stored
            coEvery { updateFromRemote(any(), any(), capture(updates)) } answers { secondArg() }
        }
        val downloadProvider = mockk<DownloadProvider> {
            every { isChapterDirNameChanged(any(), any()) } returns false
        }
        val source = mockk<Source> { every { id } returns manga.source }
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

    enum class Access { OPEN, UNLOCKED, LOCKED, WAITING, WAIT_OVER }
}
