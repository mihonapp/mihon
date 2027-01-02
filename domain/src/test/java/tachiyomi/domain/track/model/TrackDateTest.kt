package tachiyomi.domain.track.model

import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.time.Instant

class TrackDateTest {

    // The database, the backups and the offline queue keep dates in this form
    @ParameterizedTest
    @MethodSource("dates")
    fun `is written as text and read back`(date: TrackDate, text: String) {
        date.toString() shouldBe text
        TrackDate.parse(text) shouldBe date
        Json.encodeToString(date) shouldBe "\"$text\""
        Json.decodeFromString<TrackDate>("\"$text\"") shouldBe date
    }

    companion object {
        @JvmStatic
        fun dates() = listOf(
            arguments(TrackDate.Day(LocalDate(2026, 12, 20)), "2026-12-20"),
            arguments(TrackDate.Moment(Instant.parse("2026-12-20T15:43:00Z")), "2026-12-20T15:43:00Z"),
            arguments(TrackDate.Moment(Instant.parse("2026-12-20T15:43:07.123Z")), "2026-12-20T15:43:07.123Z"),
        )
    }
}
