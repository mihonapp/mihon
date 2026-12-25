package eu.kanade.tachiyomi.ui.manga.track

import androidx.compose.material3.SelectableDates
import eu.kanade.tachiyomi.util.lang.toLocalDate
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

// The date picker gives a day as its midnight in UTC, while the other dates are days in the user's time zone
class TrackSelectableDates(
    start: Boolean,
    startDate: LocalDate?,
    finishDate: LocalDate?,
    today: LocalDate,
) : SelectableDates {

    private val earliest = startDate.takeUnless { start }
    private val latest = finishDate?.takeIf { start }?.coerceAtMost(today) ?: today

    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
        val date = utcTimeMillis.toLocalDate(TimeZone.UTC)
        return (earliest == null || date >= earliest) && date <= latest
    }

    override fun isSelectableYear(year: Int): Boolean {
        return (earliest == null || year >= earliest.year) && year <= latest.year
    }
}
