package eu.kanade.tachiyomi.ui.manga.track

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Expects a [date] that [TrackSelectableDates] allows. */
class TrackSelectableTimes(
    private val date: LocalDate,
    start: Boolean,
    startDate: Instant?,
    finishDate: Instant?,
    now: Instant,
    private val timeZone: TimeZone,
) {

    private val earliest = startDate.takeUnless { start } ?: Instant.DISTANT_PAST
    private val latest = finishDate?.takeIf { start }?.coerceAtMost(now) ?: now

    fun closestTo(time: LocalTime): LocalTime {
        return toInstant(time).coerceAtMost(latest).coerceAtLeast(earliest).toLocalDateTime(timeZone).time
    }

    fun select(time: LocalTime): Instant? {
        val instant = toInstant(time)
        // The time picker has no seconds, so the minute of the start is allowed and means the start itself
        val isAllowed = instant <= latest && instant + 1.minutes > earliest
        return instant.coerceAtLeast(earliest).takeIf { isAllowed }
    }

    private fun toInstant(time: LocalTime): Instant {
        return date.atTime(time).toInstant(timeZone, TransitionHandler.USE_OFFSET_BEFORE)
    }
}
