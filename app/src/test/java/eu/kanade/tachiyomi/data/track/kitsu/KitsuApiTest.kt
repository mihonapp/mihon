package eu.kanade.tachiyomi.data.track.kitsu

import eu.kanade.tachiyomi.KIRITIMATI
import eu.kanade.tachiyomi.data.track.FakeTrackerServer
import eu.kanade.tachiyomi.data.track.timeZoneContext
import eu.kanade.tachiyomi.data.track.trackedEntry
import eu.kanade.tachiyomi.data.track.trackerJson
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Instant

class KitsuApiTest {

    private val startDate = TrackDate.Moment(Instant.parse("2026-12-20T20:43:07.123Z"))
    private val finishDate = TrackDate.Moment(Instant.parse("2026-12-24T09:05:00Z"))

    @Test
    fun `sends reading dates with their time`() = runTest {
        val server = FakeTrackerServer { UPDATED }

        val _ = api(server).updateLibManga(entry(startDate, finishDate))

        server.sentVariable("startedAt") shouldBe JsonPrimitive("2026-12-20T20:43:07.123Z")
        server.sentVariable("finishedAt") shouldBe JsonPrimitive("2026-12-24T09:05:00Z")
    }

    @Test
    fun `sends missing reading dates as null, which removes them`() = runTest {
        val server = FakeTrackerServer { UPDATED }

        val _ = api(server).updateLibManga(entry())

        server.sentVariable("startedAt") shouldBe JsonNull
        server.sentVariable("finishedAt") shouldBe JsonNull
    }

    @Test
    fun `reads reading dates with their time`() = runTest {
        val server = FakeTrackerServer {
            found(""""2026-12-20T20:43:07.123Z"""", """"2026-12-24T09:05:00Z"""")
        }

        val track = api(server).findLibManga(entry())!!

        track.started_reading_date shouldBe startDate
        track.finished_reading_date shouldBe finishDate
    }

    private fun api(server: FakeTrackerServer): KitsuApi {
        return KitsuApi(3, server.client, mockk(), trackerJson, timeZoneContext(KIRITIMATI))
    }

    private fun entry(startDate: TrackDate? = null, finishDate: TrackDate? = null) =
        trackedEntry(Kitsu.READING, startDate, finishDate)

    private fun FakeTrackerServer.sentVariable(name: String) = lastJson["variables"]!!.jsonObject[name]

    private companion object {
        const val UPDATED =
            """{"data": {"libraryEntry": {"__typename": "LibraryEntryMutations", "update": {
                "__typename": "LibraryEntryUpdatePayload", "errors": null,
                "libraryEntry": {"__typename": "LibraryEntry", "id": "5"}}}}}"""

        fun found(startedAt: String, finishedAt: String) =
            """{"data": {"findMangaById": {"__typename": "Manga", "id": "7", "titles": {"preferred": "Title"},
                "chapterCount": 9, "staff": {"nodes": []}, "posterImage": null, "description": {},
                "status": "CURRENT", "subtype": "MANGA", "startDate": null, "slug": "title",
                "averageRating": null, "myLibraryEntry": {"id": "5", "private": false, "progress": 1,
                    "rating": null, "status": "CURRENT", "startedAt": $startedAt,
                    "finishedAt": $finishedAt}}}}"""
    }
}
