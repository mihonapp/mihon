package eu.kanade.tachiyomi.data.track.panelfall

import android.net.Uri
import androidx.core.net.toUri
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.data.track.panelfall.dto.PFEntryResponse
import eu.kanade.tachiyomi.data.track.panelfall.dto.PFSearchResponse
import eu.kanade.tachiyomi.data.track.panelfall.dto.PFSeriesResponse
import eu.kanade.tachiyomi.data.track.panelfall.dto.PFToken
import eu.kanade.tachiyomi.data.track.panelfall.dto.PFUser
import eu.kanade.tachiyomi.network.DELETE
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.network.parseAs
import eu.kanade.tachiyomi.util.PkceUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.util.Base64
import kotlin.math.floor
import kotlin.time.Duration.Companion.minutes
import tachiyomi.domain.track.model.Track as DomainTrack

class PanelfallApi(
    private val trackerId: Long,
    baseClient: OkHttpClient,
    interceptor: PanelfallInterceptor,
    private val json: Json,
) {

    // Panelfall allows 60 requests a minute per token
    private val client = baseClient.newBuilder()
        .rateLimit(permits = 55, period = 1.minutes)
        .build()

    private val authClient = client.newBuilder().addInterceptor(interceptor).build()

    suspend fun search(query: String): List<TrackSearch> = withContext(Dispatchers.IO) {
        val url = "$API_URL/series".toUri().buildUpon()
            .appendQueryParameter("q", query.take(100))
            .build()
        with(json) {
            authClient.newCall(GET(url.toString()))
                .awaitSuccess()
                .parseAs<PFSearchResponse>()
                .results
                .mapNotNull { it.toTrackSearch(trackerId) }
        }
    }

    suspend fun getMangaDetails(number: Long): TrackSearch? = withContext(Dispatchers.IO) {
        with(json) {
            try {
                authClient.newCall(GET("$API_URL/series/$number"))
                    .awaitSuccess()
                    .parseAs<PFSeriesResponse>()
                    .series
                    .toTrackSearch(trackerId)
            } catch (e: HttpException) {
                if (e.code == 404) null else throw e
            }
        }
    }

    /** The reader's entry for this series, or null when it isn't in their library. */
    suspend fun findLibManga(track: Track): Track? = withContext(Dispatchers.IO) {
        with(json) {
            try {
                authClient.newCall(GET("$API_URL/library/${track.remote_id}"))
                    .awaitSuccess()
                    .parseAs<PFEntryResponse>()
                    .entry
                    .toTrack(trackerId, track)
            } catch (e: HttpException) {
                if (e.code == 404) null else throw e
            }
        }
    }

    /** Adds or updates the entry (Panelfall's PATCH does both). */
    suspend fun updateLibManga(track: Track): Track = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("shelf", track.status.toShelf())
            put("chapter", floor(track.last_chapter_read).toInt().coerceAtLeast(0))
            val score = track.score.toInt()
            if (score in 1..10) put("score", score) else put("score", JsonNull)
        }.toString().toRequestBody(jsonMime)

        val request = Request.Builder()
            .url("$API_URL/library/${track.remote_id}")
            .patch(body)
            .build()
        with(json) {
            authClient.newCall(request)
                .awaitSuccess()
                .parseAs<PFEntryResponse>()
                .entry
                .applyTo(track)
        }
        track
    }

    suspend fun deleteLibManga(track: DomainTrack) {
        withContext(Dispatchers.IO) {
            authClient.newCall(DELETE("$API_URL/library/${track.remoteId}"))
                .awaitSuccess()
                .close()
        }
    }

    suspend fun getCurrentUser(): PFUser = withContext(Dispatchers.IO) {
        with(json) {
            authClient.newCall(GET("$API_URL/me"))
                .awaitSuccess()
                .parseAs<PFUser>()
        }
    }

    suspend fun getAccessToken(code: String): String = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", CLIENT_ID)
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("code_verifier", codeVerifier)
            .build()
        with(json) {
            client.newCall(POST("$API_URL/oauth/token", body = form))
                .awaitSuccess()
                .parseAs<PFToken>()
                .accessToken
        }
    }

    fun verifyOAuthState(state: String): Boolean = state.isNotEmpty() && state == oauthState

    companion object {
        private const val BASE_URL = "https://panelfall.com"
        private const val API_URL = "$BASE_URL/api/v1"
        private const val CLIENT_ID = "mihon"
        private const val REDIRECT_URI = "app.mihon://panelfall-auth"

        private var codeVerifier: String = ""
        private var oauthState: String = ""

        fun authUrl(): Uri {
            val codes = PkceUtil.generateS256Codes()
            codeVerifier = codes.codeVerifier
            val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            oauthState = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            return "$BASE_URL/oauth/authorize".toUri().buildUpon()
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("client_id", CLIENT_ID)
                .appendQueryParameter("redirect_uri", REDIRECT_URI)
                .appendQueryParameter("state", oauthState)
                .appendQueryParameter("code_challenge", codes.codeChallenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .build()
        }
    }
}

internal fun Long.toShelf(): String = when (this) {
    Panelfall.READING -> "reading"
    Panelfall.COMPLETED -> "completed"
    Panelfall.ON_HOLD -> "marinating"
    Panelfall.DROPPED -> "dropped"
    Panelfall.PLAN_TO_READ -> "plan"
    else -> "reading"
}

internal fun String?.toStatus(): Long = when (this) {
    "reading" -> Panelfall.READING
    "completed" -> Panelfall.COMPLETED
    "marinating" -> Panelfall.ON_HOLD
    "dropped" -> Panelfall.DROPPED
    "plan" -> Panelfall.PLAN_TO_READ
    else -> Panelfall.PLAN_TO_READ
}
