package eu.kanade.tachiyomi.ui.manga.track

import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class TrackSelectableTimesTest {

    private val timeZone = TimeZoneContext.System.get("Pacific/Auckland")
    private val started = Instant.parse("2026-12-20T14:05:37+13:00")
    private val finished = Instant.parse("2026-12-22T09:30:20+13:00")
    private val now = Instant.parse("2026-12-25T20:43:07+13:00")

    @Test
    fun `allows a finish time from the start on`() {
        val times = selectableTimes("2026-12-20", start = false, startDate = started, finishDate = finished)

        times.select(LocalTime(14, 4)) shouldBe null
        times.select(LocalTime(14, 5)) shouldBe started
        times.select(LocalTime(14, 6)) shouldBe Instant.parse("2026-12-20T14:06:00+13:00")
        times.select(LocalTime(23, 59)) shouldBe Instant.parse("2026-12-20T23:59:00+13:00")
    }

    @Test
    fun `allows a start time up to the finish`() {
        val times = selectableTimes("2026-12-22", start = true, startDate = started, finishDate = finished)

        times.select(LocalTime(0, 0)) shouldBe Instant.parse("2026-12-22T00:00:00+13:00")
        times.select(LocalTime(9, 30)) shouldBe Instant.parse("2026-12-22T09:30:00+13:00")
        times.select(LocalTime(9, 31)) shouldBe null
    }

    private fun selectableTimes(
        date: String,
        start: Boolean,
        startDate: Instant?,
        finishDate: Instant?,
    ) = TrackSelectableTimes(
        date = LocalDate.parse(date),
        start = start,
        startDate = startDate,
        finishDate = finishDate,
        now = now,
        timeZone = timeZone,
    )
}
