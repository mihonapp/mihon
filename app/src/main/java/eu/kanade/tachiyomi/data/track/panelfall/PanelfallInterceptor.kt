package eu.kanade.tachiyomi.data.track.panelfall

import eu.kanade.tachiyomi.BuildConfig
import okhttp3.Interceptor
import okhttp3.Response

class PanelfallInterceptor(private val panelfall: Panelfall) : Interceptor {

    /** The access token from /api/v1/oauth/token. It doesn't expire. */
    @Volatile
    private var token: String? = panelfall.restoreToken()

    override fun intercept(chain: Interceptor.Chain): Response {
        val current = token ?: throw Exception("Not authenticated with Panelfall")
        return chain.request().newBuilder()
            .header("Authorization", "Bearer $current")
            .header("User-Agent", "Mihon v${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
            .build()
            .let(chain::proceed)
    }

    fun setToken(token: String?) {
        this.token = token
    }
}
