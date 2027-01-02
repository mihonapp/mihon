package eu.kanade.tachiyomi.ui.manga.track

import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.jupiter.api.Test

class TrackSelectableDatesTest {

    @Test
    fun `allows a finish date from the start date to today`() {
        val dates = selectableDates(start = false, startDate = "2026-12-20", finishDate = "2026-12-22")

        dates.isSelectable("2026-12-19") shouldBe false
        dates.isSelectable("2026-12-20") shouldBe true
        dates.isSelectable("2026-12-25") shouldBe true
        dates.isSelectable("2026-12-26") shouldBe false
        dates.isSelectableYear(2025) shouldBe false
        dates.isSelectableYear(2026) shouldBe true
        dates.isSelectableYear(2027) shouldBe false
    }

    @Test
    fun `allows a start date up to the finish date`() {
        val dates = selectableDates(start = true, startDate = "2026-12-20", finishDate = "2026-12-22")

        dates.isSelectable("2020-01-01") shouldBe true
        dates.isSelectable("2026-12-22") shouldBe true
        dates.isSelectable("2026-12-23") shouldBe false
    }

    private fun selectableDates(start: Boolean, startDate: String?, finishDate: String?) = TrackSelectableDates(
        start = start,
        startDate = startDate?.let(LocalDate::parse),
        finishDate = finishDate?.let(LocalDate::parse),
        today = LocalDate.parse("2026-12-25"),
    )

    private fun TrackSelectableDates.isSelectable(day: String): Boolean {
        return isSelectableDate(LocalDate.parse(day).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds())
    }
}
