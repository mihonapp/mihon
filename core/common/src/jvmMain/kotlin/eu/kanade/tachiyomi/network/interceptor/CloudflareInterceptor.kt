package eu.kanade.tachiyomi.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response

// Named CloudflareInterceptor in the same package as Android so extensions that inspect
// network.client.interceptors for CloudflareInterceptor find it on Desktop JVM as well.
class CloudflareInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (isCloudflareChallenge(response)) {
            response.close()
            throw CloudflareChallengeException(request.url.toString())
        }

        return response
    }

    private fun isCloudflareChallenge(response: Response): Boolean {
        if (response.code !in CHALLENGE_STATUS_CODES) return false
        return response.header("cf-mitigated").equals("challenge", ignoreCase = true)
    }

    companion object {
        private val CHALLENGE_STATUS_CODES = setOf(403, 503)
    }
}
