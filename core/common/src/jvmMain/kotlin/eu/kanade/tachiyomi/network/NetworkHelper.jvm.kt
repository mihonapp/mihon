package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import okhttp3.OkHttpClient
import java.io.File

actual class NetworkHelper(
    private val cacheDir: File,
    private val preferences: NetworkPreferences,
    cookieJar: JvmCookieJar = JvmCookieJar(),
) {

    actual val cookieJar: ManagedCookieJar = cookieJar

    actual val client: OkHttpClient by lazy {
        createBaseClientBuilder(
            cacheDir = cacheDir,
            cookieJar = cookieJar,
            preferences = preferences,
            defaultUserAgentProvider = ::defaultUserAgentProvider,
        )
            .addInterceptor(CloudflareInterceptor())
            .build()
    }

    /**
     * @deprecated Since extension-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    actual val cloudflareClient: OkHttpClient get() = client

    actual fun defaultUserAgentProvider(): String = preferences.defaultUserAgent.get().trim()
}
