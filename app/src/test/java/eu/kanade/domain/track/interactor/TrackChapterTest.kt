package eu.kanade.domain.track.interactor

import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.store.DelayedTrackingStore
import eu.kanade.tachiyomi.InMemorySharedPreferences
import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.data.track.TestTracker
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.COMPLETED
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.PLAN_TO_READ
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.READING
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.REREADING
import eu.kanade.tachiyomi.data.track.trackedEntry
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.util.DefaultTimeZone
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import tachiyomi.domain.chapter.model.ReadingProgress
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import eu.kanade.tachiyomi.data.database.models.Track as DbTrack

@DefaultTimeZone(KIRITIMATI)
class TrackChapterTest {

    private val now = Instant.parse("2026-12-20T20:43:07Z")
    private val today = TrackDate.Day(LocalDate(2026, 12, 21))
    private val earlierDay = TrackDate.Day(LocalDate(2026, 12, 1))

    private val tracker = TestTracker()
    private val delayedTrackingStore = DelayedTrackingStore(
        mockk { every { getSharedPreferences(any(), any()) } returns InMemorySharedPreferences() },
    )

    @BeforeEach
    fun setUp() {
        mockkObject(Clock.System)
        every { Clock.System.now() } returns now
    }

    @AfterEach
    fun tearDown() = unmockkObject(Clock.System)

    @Test
    fun `reading the last chapter sets the finish date`() = runTest {
        read(entry(READING, progress = 8.0), chapter = 9.0)

        tracker.sentTracks.single().finishDate shouldBe today
    }

    @Test
    fun `reading another chapter sets no finish date`() = runTest {
        read(entry(READING, progress = 7.0), chapter = 8.0)

        tracker.sentTracks.single().finishDate shouldBe null
    }

    @Test
    fun `a completed entry gets no dates`() = runTest {
        read(entry(COMPLETED), chapter = 9.0)

        val track = tracker.sentTracks.single()
        track.startDate shouldBe null
        track.finishDate shouldBe null
    }

    @ParameterizedTest
    @ValueSource(doubles = [0.5, 1.0, 1.1, 12.0])
    fun `the first chapter read sets a missing start date`(chapter: Double) = runTest {
        read(entry(PLAN_TO_READ), chapter)

        tracker.sentTracks.single().startDate shouldBe today
    }

    @Test
    fun `the first chapter read keeps the start date`() = runTest {
        read(entry(PLAN_TO_READ, startDate = earlierDay), chapter = 1.0)

        tracker.sentTracks.single().startDate shouldBe earlierDay
    }

    @ParameterizedTest
    @CsvSource("1.0, 1.5", "56.0, 57.0")
    fun `an entry with progress gets no start date`(progress: Double, chapter: Double) = runTest {
        read(entry(READING, progress), chapter)

        tracker.sentTracks.single().startDate shouldBe null
    }

    @Test
    fun `a reread gets no start date`() = runTest {
        read(entry(REREADING), chapter = 1.0)

        tracker.sentTracks.single().startDate shouldBe null
    }

    @Test
    fun `chapters read offline are sent with the days they were read on`() = runTest {
        val entry = entry(PLAN_TO_READ)
        tracker.isOffline = true
        read(entry, chapter = 1.0)
        every { Clock.System.now() } returns now + 2.days
        read(entry, chapter = 9.0)

        tracker.isOffline = false
        every { Clock.System.now() } returns now + 5.days
        read(entry, chapter = 9.0)

        val track = tracker.sentTracks.single()
        track.startDate shouldBe today
        track.finishDate shouldBe TrackDate.Day(LocalDate(2026, 12, 23))
        delayedTrackingStore.getItems().shouldBeEmpty()
    }

    @Test
    fun `a chapter read online after others waited has its own day`() = runTest {
        val entry = entry(PLAN_TO_READ)
        tracker.isOffline = true
        read(entry, chapter = 1.0)

        tracker.isOffline = false
        every { Clock.System.now() } returns now + 5.days
        read(entry, chapter = 9.0)

        val track = tracker.sentTracks.single()
        track.startDate shouldBe today
        track.finishDate shouldBe TrackDate.Day(LocalDate(2026, 12, 26))
    }

    @Test
    fun `a new volume is sent without a new chapter`() = runTest {
        tracker.supportsVolumes = true
        val item = entry(PLAN_TO_READ, progress = 8.0).apply { total_volumes = 2 }

        read(item, chapter = 8.0, volume = 2.0)

        val track = tracker.sentTracks.single()
        track.status shouldBe PLAN_TO_READ
        track.lastReadVolume shouldBe 2.0
        track.finishDate shouldBe null
    }

    @Test
    fun `reading a volume-only entry tracks progress and finishes on the last volume`() = runTest {
        tracker.supportsVolumes = true
        val item = entry(PLAN_TO_READ).apply { total_volumes = 5 }

        read(item, chapter = 0.0, volume = 1.0)
        read(item, chapter = 0.0, volume = 5.0)

        val first = tracker.sentTracks[0]
        first.status shouldBe READING
        first.lastReadVolume shouldBe 1.0
        first.startDate shouldBe today
        first.finishDate shouldBe null

        val last = tracker.sentTracks[1]
        last.status shouldBe COMPLETED
        last.lastReadVolume shouldBe 5.0
        last.lastReadChapter shouldBe 9.0
        last.finishDate shouldBe today
    }

    @Test
    fun `a tracker without volumes gets only the chapter`() = runTest {
        read(entry(READING, progress = 7.0), chapter = 8.0, volume = 2.0)

        val track = tracker.sentTracks.single()
        track.lastReadVolume shouldBe 0.0
        track.lastReadChapter shouldBe 8.0
    }

    private fun entry(status: Long, progress: Double = 0.0, startDate: TrackDate? = null): DbTrack {
        return trackedEntry(status, startDate).apply {
            id = TRACK_ID
            last_chapter_read = progress
            total_chapters = 9
        }
    }

    private suspend fun read(entry: DbTrack, chapter: Double, volume: Double? = null) {
        TrackChapter(
            getTracks = mockk { coEvery { await(any()) } returns listOf(entry.toDomainTrack()!!) },
            trackerManager = mockk { every { this@mockk.get(any()) } returns tracker },
            upsertTrack = mockk(relaxed = true),
            delayedTrackingStore = delayedTrackingStore,
        ).await(mockk(), mangaId = 1, progress = ReadingProgress(volume, chapter), setupJobOnFailure = false)
    }

    private companion object {
        const val TRACK_ID = 5L
    }
}
