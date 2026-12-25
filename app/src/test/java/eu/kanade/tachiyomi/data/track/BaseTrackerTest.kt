package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.PAGO_PAGO
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.COMPLETED
import eu.kanade.tachiyomi.data.track.TestTracker.Companion.READING
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Clock
import kotlin.time.Instant

class BaseTrackerTest {

    private val now = Instant.parse("2026-12-20T20:43:07Z")
    private val today = TrackDate.Day(LocalDate(2026, 12, 21))
    private val earlierDay = TrackDate.Day(LocalDate(2026, 12, 1))
    private val tracker = TestTracker(timeZone = KIRITIMATI)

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
        TestTracker(timeZone = timeZone).toTrackDate(now) shouldBe TrackDate.Day(LocalDate.parse(day))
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
}
