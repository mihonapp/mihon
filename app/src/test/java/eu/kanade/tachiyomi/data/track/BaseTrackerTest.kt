package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.PAGO_PAGO
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.COMPLETED
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.PLAN_TO_READ
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.READING
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.REREADING
import io.kotest.matchers.shouldBe
import io.mockk.every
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
import tachiyomi.domain.track.model.TrackDate
import java.util.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant

@DefaultTimeZone(KIRITIMATI)
class BaseTrackerTest {

    private val now = Instant.parse("2026-12-20T20:43:07Z")
    private val today = TrackDate.Day(LocalDate(2026, 12, 21))
    private val earlierDay = TrackDate.Day(LocalDate(2026, 12, 1))
    private val tracker = TestTracker()

    @BeforeEach
    fun setUp() {
        mockkObject(Clock.System)
        every { Clock.System.now() } returns now
    }

    @AfterEach
    fun tearDown() = unmockkObject(Clock.System)

    @ParameterizedTest
    @CsvSource("$KIRITIMATI, 2026-12-21", "$PAGO_PAGO, 2026-12-20")
    fun `a tracker of days dates reading by the user's day`(timeZone: String, day: String) {
        TimeZone.setDefault(TimeZone.getTimeZone(timeZone))

        tracker.toTrackDate(now) shouldBe TrackDate.Day(LocalDate.parse(day))
    }

    @Test
    fun `completing an entry sets a missing finish date`() = runTest {
        tracker.setRemoteStatus(trackedEntry(READING), COMPLETED)

        tracker.sentTracks.single().finishDate shouldBe today
    }

    @Test
    fun `completing an entry keeps its finish date`() = runTest {
        tracker.setRemoteStatus(trackedEntry(READING, finishDate = earlierDay), COMPLETED)

        tracker.sentTracks.single().finishDate shouldBe earlierDay
    }

    @ParameterizedTest
    @ValueSource(ints = [1, 5])
    fun `setting the first read chapter by hand starts the entry`(chapter: Int) = runTest {
        tracker.setRemoteProgress(trackedEntry(PLAN_TO_READ), chapterNumber = chapter)

        val track = tracker.sentTracks.single()
        track.status shouldBe READING
        track.startDate shouldBe today
        track.finishDate shouldBe null
    }

    @Test
    fun `setting the first read chapter by hand keeps the start date`() = runTest {
        tracker.setRemoteProgress(trackedEntry(PLAN_TO_READ, startDate = earlierDay), chapterNumber = 1)

        tracker.sentTracks.single().startDate shouldBe earlierDay
    }

    @Test
    fun `setting a later read chapter by hand sets no start date`() = runTest {
        val track = trackedEntry(READING).apply { last_chapter_read = 1.0 }

        tracker.setRemoteProgress(track, chapterNumber = 2)

        tracker.sentTracks.single().startDate shouldBe null
    }

    @Test
    fun `setting the first read chapter of a reread by hand sets no start date`() = runTest {
        tracker.setRemoteProgress(trackedEntry(REREADING), chapterNumber = 1)

        val track = tracker.sentTracks.single()
        track.status shouldBe REREADING
        track.startDate shouldBe null
    }

    @Test
    fun `setting the last chapter by hand starts and completes the entry`() = runTest {
        val track = trackedEntry(PLAN_TO_READ).apply {
            total_volumes = 2
            total_chapters = 9
        }

        tracker.setRemoteProgress(track, chapterNumber = 9)

        val sentTrack = tracker.sentTracks.single()
        sentTrack.status shouldBe COMPLETED
        sentTrack.lastReadVolume shouldBe 2.0
        sentTrack.startDate shouldBe today
        sentTrack.finishDate shouldBe today
    }

    @Test
    fun `setting the last volume by hand starts and completes the entry`() = runTest {
        val track = trackedEntry(PLAN_TO_READ).apply {
            total_volumes = 2
            total_chapters = 9
        }

        tracker.setRemoteProgress(track, volumeNumber = 2)

        val sentTrack = tracker.sentTracks.single()
        sentTrack.status shouldBe COMPLETED
        sentTrack.lastReadVolume shouldBe 2.0
        sentTrack.lastReadChapter shouldBe 9.0
        sentTrack.startDate shouldBe today
        sentTrack.finishDate shouldBe today
    }

    @Test
    fun `setting the last volume while reading chapters does not complete the entry`() = runTest {
        val track = trackedEntry(READING).apply {
            total_volumes = 5
            total_chapters = 20
            last_chapter_read = 17.0
        }

        tracker.setRemoteProgress(track, volumeNumber = 5)

        val sentTrack = tracker.sentTracks.single()
        sentTrack.status shouldBe READING
        sentTrack.lastReadVolume shouldBe 5.0
        sentTrack.lastReadChapter shouldBe 17.0
        sentTrack.finishDate shouldBe null
    }
}
