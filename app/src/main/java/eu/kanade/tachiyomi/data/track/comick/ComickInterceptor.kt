package eu.kanade.tachiyomi.data.track.comick

import eu.kanade.tachiyomi.data.track.comick.dto.ComickOAuth
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

class ComickInterceptor(
    private val comick: Comick,
    private val json: Json,
) : Interceptor {

    @Volatile
    private var oauth: ComickOAuth? = comick.restoreToken()

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()

        var currentAuth = oauth ?: throw ComickNotAuthenticated()
        if (currentAuth.isExpired()) {
            currentAuth = refreshToken(chain, currentAuth)
        }

        val response = chain.proceed(originalRequest.withAuth(currentAuth))
        if (response.code != 401) return response

        // Comick can revoke an access token before it expires; its docs ask clients to refresh and retry once
        response.close()
        val refreshedAuth = refreshToken(chain, currentAuth, force = true)
        return chain.proceed(originalRequest.withAuth(refreshedAuth))
    }

    private fun refreshToken(
        chain: Interceptor.Chain,
        usedAuth: ComickOAuth,
        force: Boolean = false,
    ): ComickOAuth = synchronized(this) {
        val latestAuth = oauth ?: throw ComickNotAuthenticated()
        val refreshedMeanwhile = latestAuth.accessToken != usedAuth.accessToken
        if (refreshedMeanwhile || (!force && !latestAuth.isExpired())) return@synchronized latestAuth

        // Refresh tokens are single-use, so this must always send the newest one and store its replacement
        val response = try {
            chain.proceed(ComickApi.refreshTokenRequest(latestAuth.refreshToken))
        } catch (e: IOException) {
            throw ComickTokenRefreshFailed(e)
        }

        if (response.isSuccessful) {
            val refreshedAuth = with(json) { response.parseAs<ComickOAuth>() }
            setAuth(refreshedAuth)
            return@synchronized refreshedAuth
        }

        val code = response.code
        val isInvalidGrant = response.use { it.body.string().contains("invalid_grant") }
        if (isInvalidGrant) {
            // The login was revoked or expired on Comick's side, so only logging in again can fix it
            comick.logout()
            throw ComickLoginExpired()
        }
        throw ComickTokenRefreshFailed(IOException("HTTP error $code"))
    }

    private fun Request.withAuth(auth: ComickOAuth): Request = newBuilder()
        .header("Authorization", "Bearer ${auth.accessToken}")
        .build()

    fun setAuth(oauth: ComickOAuth?) {
        this.oauth = oauth

        comick.saveToken(oauth)
    }
}

class ComickNotAuthenticated : IOException("Not authenticated with Comick")
class ComickLoginExpired : IOException("Comick: Login has expired, log in again in Settings > Tracking")
class ComickTokenRefreshFailed(cause: Throwable) : IOException("Comick: Failed to refresh account token", cause)
