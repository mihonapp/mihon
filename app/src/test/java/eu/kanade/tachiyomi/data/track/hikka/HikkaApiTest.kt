package eu.kanade.tachiyomi.data.track.hikka

import android.net.Uri
import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.data.track.FakeTrackerServer
import eu.kanade.tachiyomi.data.track.mockUri
import eu.kanade.tachiyomi.data.track.timeZoneContext
import eu.kanade.tachiyomi.data.track.trackedEntry
import eu.kanade.tachiyomi.data.track.trackerJson
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Instant

class HikkaApiTest {

    private val startDate = TrackDate.Moment(Instant.parse("2026-12-20T20:43:07Z"))
    private val finishDate = TrackDate.Moment(Instant.parse("2026-12-24T09:05:00Z"))

    @BeforeEach
    fun setUp() = mockUri()

    @AfterEach
    fun tearDown() = unmockkStatic(Uri::class)

    @Test
    fun `sends reading dates with their time`() = runTest {
        val server = FakeTrackerServer { read() }

        val _ = api(server).updateUserManga(entry(startDate, finishDate))

        server.lastJson["start_date"] shouldBe JsonPrimitive(startDate.instant.epochSeconds)
        server.lastJson["end_date"] shouldBe JsonPrimitive(finishDate.instant.epochSeconds)
    }

    @Test
    fun `sends missing reading dates as null, which removes them`() = runTest {
        val server = FakeTrackerServer { read() }

        val _ = api(server).updateUserManga(entry())

        server.lastJson["start_date"] shouldBe JsonNull
        server.lastJson["end_date"] shouldBe JsonNull
    }

    @Test
    fun `reads reading dates with their time`() = runTest {
        val server = FakeTrackerServer {
            read(startDate = startDate.instant.epochSeconds, endDate = finishDate.instant.epochSeconds)
        }

        val track = api(server).getRead(entry())!!.toTrack(trackerId = 10)

        track.started_reading_date shouldBe startDate
        track.finished_reading_date shouldBe finishDate
    }

    private fun api(server: FakeTrackerServer): HikkaApi {
        return HikkaApi(10, server.client, mockk(), trackerJson, timeZoneContext(KIRITIMATI))
    }

    private fun entry(startDate: TrackDate? = null, finishDate: TrackDate? = null) =
        trackedEntry(Hikka.READING, startDate, finishDate)

    private fun read(startDate: Long? = null, endDate: Long? = null) =
        """{"reference": "a", "note": null, "updated": 1, "created": 1, "status": "reading", "chapters": 1,
            "volumes": 0, "rereads": 0, "score": 0, "start_date": $startDate, "end_date": $endDate}"""
}
