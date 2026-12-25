package eu.kanade.tachiyomi.util.lang

import android.content.Context
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toInstant
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toLocalDateTime
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.time.format.DateTimeFormatter
import kotlin.math.absoluteValue
import kotlin.time.Clock
import kotlin.time.Instant

fun LocalDateTime.toDateTimestampString(dateTimeFormatter: DateTimeFormatter): String {
    val javaLocalDateTime = this.toJavaLocalDateTime()
    return dateTimeFormatter.format(javaLocalDateTime)
}

fun Instant.toTimestampString(timeFormatter: DateTimeFormatter, timeZone: TimeZone): String {
    return timeFormatter.format(toLocalDateTime(timeZone).toJavaLocalDateTime())
}

fun Long.convertEpochMillisZone(
    from: TimeZone,
    to: TimeZone,
): Long {
    return Instant.fromEpochMilliseconds(this)
        .toLocalDateTime(from)
        // Keeps the date when clocks go forward at midnight
        .toInstant(to, TransitionHandler.USE_OFFSET_BEFORE)
        .toEpochMilliseconds()
}

fun Long.toLocalDate(timeZone: TimeZone): LocalDate {
    return Instant.fromEpochMilliseconds(this).toLocalDate(timeZone)
}

fun Instant.toLocalDate(timeZone: TimeZone): LocalDate {
    return toLocalDateTime(timeZone).date
}

fun Instant.toJavaLocalDate(timeZone: TimeZone): java.time.LocalDate {
    return this.toLocalDate(timeZone).toJavaLocalDate()
}

fun LocalDate.toRelativeString(
    context: Context,
    relative: Boolean = true,
    dateFormat: DateTimeFormatter,
    timeZone: TimeZone,
): String {
    if (!relative) {
        return dateFormat.format(this.toJavaLocalDate())
    }
    val today = Clock.System.now().toLocalDate(timeZone)
    val difference = this.daysUntil(today)
    return when {
        difference < -7 -> dateFormat.format(this.toJavaLocalDate())
        difference < 0 -> context.pluralStringResource(
            MR.plurals.upcoming_relative_time,
            difference.absoluteValue,
            difference.absoluteValue,
        )

        difference < 1 -> context.stringResource(MR.strings.relative_time_today)
        difference < 7 -> context.pluralStringResource(
            MR.plurals.relative_time,
            difference,
            difference,
        )

        else -> dateFormat.format(this.toJavaLocalDate())
    }
}
