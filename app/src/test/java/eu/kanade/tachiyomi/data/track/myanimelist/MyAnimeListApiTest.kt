package eu.kanade.tachiyomi.data.track.myanimelist

import android.net.Uri
import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.data.track.FakeTrackerServer
import eu.kanade.tachiyomi.data.track.mockUri
import eu.kanade.tachiyomi.data.track.trackedEntry
import eu.kanade.tachiyomi.data.track.trackerJson
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import okhttp3.FormBody
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.util.DefaultTimeZone
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.domain.track.model.TrackDate

@DefaultTimeZone(KIRITIMATI)
class MyAnimeListApiTest {

    private val startDate = TrackDate.Day(LocalDate(2026, 12, 20))
    private val finishDate = TrackDate.Day(LocalDate(2026, 12, 24))

    @BeforeEach
    fun setUp() = mockUri()

    @AfterEach
    fun tearDown() = unmockkStatic(Uri::class)

    @Test
    fun `sends reading dates as days`() = runTest {
        val server = FakeTrackerServer { STATUS_WITHOUT_DATES }

        val _ = api(server).updateItem(entry(startDate, finishDate))

        server.sentField("start_date") shouldBe "2026-12-20"
        server.sentField("finish_date") shouldBe "2026-12-24"
    }

    @Test
    fun `sends missing reading dates as empty, which removes them`() = runTest {
        val server = FakeTrackerServer { STATUS_WITHOUT_DATES }

        val _ = api(server).updateItem(entry())

        server.sentField("start_date") shouldBe ""
        server.sentField("finish_date") shouldBe ""
    }

    @Test
    fun `keeps the reading dates after an update, whose answer leaves them out`() = runTest {
        val server = FakeTrackerServer { STATUS_WITHOUT_DATES }

        val track = api(server).updateItem(entry(startDate, finishDate))

        track.started_reading_date shouldBe startDate
        track.finished_reading_date shouldBe finishDate
    }

    @ParameterizedTest
    @CsvSource(
        "2026-12-20, 2026-12-20",
        "2026-12, 2026-12-01",
        "2026, 2026-01-01",
    )
    fun `reads reading dates, also incomplete ones`(date: String, expected: String) = runTest {
        val status = """{"is_rereading": false, "status": "reading", "num_volumes_read": 0,
            "num_chapters_read": 1, "score": 0, "start_date": "$date", "finish_date": "$date"}"""
        val server = FakeTrackerServer { """{"num_volumes": 3, "num_chapters": 9, "my_list_status": $status}""" }

        val track = api(server).findListItem(entry())!!

        val expectedDate = TrackDate.Day(LocalDate.parse(expected))
        track.started_reading_date shouldBe expectedDate
        track.finished_reading_date shouldBe expectedDate
    }

    @Test
    fun `drops reading dates that were removed on the site`() = runTest {
        val server = FakeTrackerServer {
            """{"num_volumes": 3, "num_chapters": 9, "my_list_status": $STATUS_WITHOUT_DATES}"""
        }

        val track = api(server).findListItem(entry(startDate, finishDate))!!

        track.started_reading_date shouldBe null
        track.finished_reading_date shouldBe null
    }

    private fun api(server: FakeTrackerServer): MyAnimeListApi {
        return MyAnimeListApi(1, server.client, mockk(), trackerJson)
    }

    private fun entry(startDate: TrackDate? = null, finishDate: TrackDate? = null) =
        trackedEntry(MyAnimeList.READING, startDate, finishDate)

    private fun FakeTrackerServer.sentField(name: String): String? {
        val form = lastRequest.body as FormBody
        return (0..<form.size).firstOrNull { form.name(it) == name }?.let(form::value)
    }

    private companion object {
        const val STATUS_WITHOUT_DATES =
            """{"is_rereading": false, "status": "reading", "num_volumes_read": 0,
                "num_chapters_read": 1, "score": 0}"""
    }
}
