package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.PAGO_PAGO
import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Instant

class BaseTrackerTest {

    private val now = Instant.parse("2026-12-20T20:43:07Z")

    @ParameterizedTest
    @CsvSource("$KIRITIMATI, 2026-12-21", "$PAGO_PAGO, 2026-12-20")
    fun `a tracker of days dates reading by the user's day`(timeZone: String, day: String) {
        TestTracker(timeZone = timeZone).toTrackDate(now) shouldBe TrackDate.Day(LocalDate.parse(day))
    }
}
