package eu.kanade.domain.track.interactor

import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.data.track.TestTracker
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.COMPLETED
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.PLAN_TO_READ
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.READING
import eu.kanade.tachiyomi.data.track.trackedEntry
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.util.DefaultTimeZone
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.model.History
import tachiyomi.domain.track.model.Track
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Clock
import kotlin.time.Instant

@DefaultTimeZone(KIRITIMATI)
class AddTracksTest {

    private val firstRead = Instant.parse("2026-11-20T20:43:07Z")
    private val lastRead = Instant.parse("2026-12-20T20:43:07Z")
    private val firstDay = TrackDate.Day(LocalDate(2026, 11, 21))
    private val lastDay = TrackDate.Day(LocalDate(2026, 12, 21))

    @BeforeEach
    fun setUp() {
        mockkObject(Clock.System)
        every { Clock.System.now() } returns Instant.parse("2026-12-26T12:00:00Z")
    }

    @AfterEach
    fun tearDown() = unmockkObject(Clock.System)

    @Test
    fun `an entry read to the end is completed on the day it was finished`() = runTest {
        val track = addTracker(readChapters = 9)

        track.status shouldBe COMPLETED
        track.lastReadChapter shouldBe 9.0
        track.startDate shouldBe firstDay
        track.finishDate shouldBe lastDay
    }

    @Test
    fun `an entry read to the end keeps the dates of the tracker`() = runTest {
        val startDate = TrackDate.Day(LocalDate(2026, 1, 1))
        val finishDate = TrackDate.Day(LocalDate(2026, 1, 2))

        val track = addTracker(readChapters = 9, startDate = startDate, finishDate = finishDate)

        track.status shouldBe COMPLETED
        track.startDate shouldBe startDate
        track.finishDate shouldBe finishDate
    }

    @Test
    fun `an entry read to the end without a history is completed today`() = runTest {
        val track = addTracker(readChapters = 9, readDates = emptyList())

        track.status shouldBe COMPLETED
        track.startDate shouldBe null
        track.finishDate shouldBe TrackDate.Day(LocalDate(2026, 12, 27))
    }

    @Test
    fun `an entry that is still being read only gets a start date`() = runTest {
        val track = addTracker(readChapters = 5)

        track.status shouldBe READING
        track.lastReadChapter shouldBe 5.0
        track.startDate shouldBe firstDay
        track.finishDate shouldBe null
    }

    @Test
    fun `the decimals of the last read chapter are kept`() = runTest {
        val track = addTracker(readChapters = 5, extraChapter = "5.5", startDate = firstDay)

        track.lastReadChapter shouldBe 5.5
    }

    @Test
    fun `a volume-only entry read to the end is completed`() = runTest {
        val tracker = TestTracker().apply { supportsVolumes = true }
        val item = trackedEntry(PLAN_TO_READ).apply {
            total_volumes = 5
            total_chapters = 9
        }
        val chapters = (1..5).map {
            Chapter.create().copy(volume = MangaOrdinal.parse("$it"), read = true)
        }
        val history = listOf(lastRead, firstRead).map { History.create().copy(readAt = it) }

        AddTracks(
            upsertTrack = mockk(relaxed = true),
            syncChapterProgressWithTrack = mockk(relaxed = true),
            getChaptersByMangaId = mockk { coEvery { await(any()) } returns chapters },
            trackerManager = mockk(),
            getHistory = mockk { coEvery { await(any()) } returns history },
        ).bind(tracker, item, mangaId = 1)

        val track = tracker.sentTracks.single()
        track.status shouldBe COMPLETED
        track.lastReadVolume shouldBe 5.0
        track.lastReadChapter shouldBe 9.0
        track.startDate shouldBe firstDay
        track.finishDate shouldBe lastDay
    }

    /** Returns the track as the tracker has it in the end. */
    private suspend fun addTracker(
        readChapters: Int,
        extraChapter: String? = null,
        readDates: List<Instant> = listOf(lastRead, firstRead),
        startDate: TrackDate? = null,
        finishDate: TrackDate? = null,
    ): Track {
        val tracker = TestTracker()
        val item = trackedEntry(PLAN_TO_READ, startDate, finishDate).apply { total_chapters = 9 }
        val chapters = (1..9).map {
            Chapter.create().copy(number = MangaOrdinal.parse("$it"), read = it <= readChapters)
        }
        val extraChapters = listOfNotNull(extraChapter).map {
            Chapter.create().copy(number = MangaOrdinal.parse(it), read = true)
        }
        val history = readDates.map { History.create().copy(readAt = it) }

        AddTracks(
            upsertTrack = mockk(relaxed = true),
            syncChapterProgressWithTrack = mockk(relaxed = true),
            getChaptersByMangaId = mockk { coEvery { await(any()) } returns chapters + extraChapters },
            trackerManager = mockk(),
            getHistory = mockk { coEvery { await(any()) } returns history },
        ).bind(tracker, item, mangaId = 1)

        return tracker.sentTracks.single()
    }
}
