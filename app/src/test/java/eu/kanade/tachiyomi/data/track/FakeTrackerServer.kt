package eu.kanade.tachiyomi.data.track

import android.net.Uri
import eu.kanade.tachiyomi.data.database.models.Track
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.datetime.TimeZoneContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import tachiyomi.domain.track.model.TrackDate

val trackerJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** Gives [answer] to every request and remembers the last one. */
class FakeTrackerServer(answer: (Request) -> String) {

    lateinit var lastRequest: Request
        private set

    val lastJson: JsonObject
        get() {
            val body = Buffer().also { lastRequest.body!!.writeTo(it) }.readUtf8()
            return trackerJson.parseToJsonElement(body).jsonObject
        }

    val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            lastRequest = chain.request()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(answer(chain.request()).toResponseBody("application/json".toMediaType()))
                .build()
        }
        .build()
}

fun timeZoneContext(id: String): TimeZoneContext = mockk {
    every { currentTimeZone() } returns TimeZoneContext.System.get(id)
}

fun trackedEntry(status: Long, startDate: TrackDate? = null, finishDate: TrackDate? = null): Track {
    return Track.create(1).also {
        it.title = "Title"
        it.remote_id = 7
        it.library_id = 5
        it.tracking_url = "https://example.org/manga/title"
        it.status = status
        it.started_reading_date = startDate
        it.finished_reading_date = finishDate
    }
}

/** Makes [Uri] build addresses, which it can't outside Android. Undo it with `unmockkStatic(Uri::class)`. */
fun mockUri() {
    mockkStatic(Uri::class)
    every { Uri.parse(any()) } answers { uri(firstArg()) }
}

private fun uri(text: String): Uri = mockk {
    every { buildUpon() } answers { uriBuilder(text) }
    every { this@mockk.toString() } returns text
}

private fun uriBuilder(text: String): Uri.Builder = mockk {
    every { appendPath(any()) } answers { uriBuilder("$text/${firstArg<String>()}") }
    every { appendQueryParameter(any(), any()) } answers {
        val separator = if ('?' in text) '&' else '?'
        uriBuilder("$text$separator${firstArg<String>()}=${secondArg<String>()}")
    }
    every { build() } answers { uri(text) }
}
