package eu.kanade.tachiyomi.data.track.mangabaka

import eu.kanade.tachiyomi.PAGO_PAGO
import eu.kanade.tachiyomi.data.track.FakeTrackerServer
import eu.kanade.tachiyomi.data.track.timeZoneContext
import eu.kanade.tachiyomi.data.track.trackedEntry
import eu.kanade.tachiyomi.data.track.trackerJson
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Test
import tachiyomi.domain.track.model.TrackDate

class MangaBakaApiTest {

    private val startDate = TrackDate.Day(LocalDate(2026, 12, 20))
    private val finishDate = TrackDate.Day(LocalDate(2026, 12, 24))

    @Test
    fun `sends reading dates as days`() = runTest {
        val server = FakeTrackerServer { "{}" }

        val _ = api(server).updateLibManga(entry(startDate, finishDate))

        server.lastJson["start_date"] shouldBe JsonPrimitive("2026-12-20")
        server.lastJson["finish_date"] shouldBe JsonPrimitive("2026-12-24")
    }

    @Test
    fun `sends missing reading dates as null, which removes them`() = runTest {
        val server = FakeTrackerServer { "{}" }

        val _ = api(server).updateLibManga(entry())

        server.lastJson["start_date"] shouldBe JsonNull
        server.lastJson["finish_date"] shouldBe JsonNull
    }

    @Test
    fun `reads reading dates, given as midnight in UTC, as days`() = runTest {
        val server = server(""""2026-12-20T00:00:00.000Z"""", """"2026-12-24T00:00:00.000Z"""")

        val track = api(server).findLibManga(entry())!!

        track.started_reading_date shouldBe startDate
        track.finished_reading_date shouldBe finishDate
    }

    private fun api(server: FakeTrackerServer): MangaBakaApi {
        return MangaBakaApi(11, server.client, mockk(), trackerJson, timeZoneContext(PAGO_PAGO))
    }

    private fun entry(startDate: TrackDate? = null, finishDate: TrackDate? = null) =
        trackedEntry(MangaBaka.READING, startDate, finishDate)

    private fun server(startDate: String, finishDate: String) = FakeTrackerServer { request ->
        if ("/library/" in request.url.toString()) {
            """{"data": {"state": "reading", "is_private": false, "start_date": $startDate,
                "finish_date": $finishDate, "progress_chapter": 1, "rating": null}}"""
        } else {
            """{"data": {"id": 7, "cover": {"raw": {"url": null}, "x250": {"x1": null}, "x350": {"x1": null}},
                "authors": null, "artists": null, "description": null, "published": {"start_date": null},
                "status": "releasing", "type": "manga", "rating": null, "titles": null}}"""
        }
    }
}
