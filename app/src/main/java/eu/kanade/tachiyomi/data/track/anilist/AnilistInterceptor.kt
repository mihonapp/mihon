package eu.kanade.tachiyomi.data.track.anilist

import eu.kanade.tachiyomi.BuildConfig
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class AnilistInterceptor(
    @Volatile private var token: AnilistToken?,
    private val onTokenExpired: () -> Unit,
    private val onAuthRevoked: () -> Unit,
) : Interceptor {

    fun updateToken(token: AnilistToken?) {
        this.token = token
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = token ?: throw IOException("Not logged into AniList")
        val expiresAt = Instant.fromEpochSeconds(token.decoded.expiresAt).minus(1.minutes)

        if (expiresAt < Clock.System.now()) {
            onTokenExpired()
            throw IOException("Token expired. Reconnect AniList in Settings.")
        }

        val response = chain.request().newBuilder()
            .addHeader("Authorization", "Bearer ${token.value}")
            .header("User-Agent", "Mihon v${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
            .build()
            .let(chain::proceed)

        // AniList answers a token it doesn't accept with a 400
        val isTokenRejected = response.code == 401 ||
            (response.code == 400 && "Invalid token" in response.peekBody(1024).string())
        if (isTokenRejected) {
            response.close()
            onAuthRevoked()
            throw IOException("AniList access revoked. Reconnect AniList in Settings.")
        }

        return response
    }
}
