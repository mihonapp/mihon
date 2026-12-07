package eu.kanade.tachiyomi.network

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import kotlinx.coroutines.CoroutineScope
import mihon.core.metro.AppCoroutineScope
import okhttp3.OkHttpClient

@Inject
@SingleIn(AppScope::class)
actual class NetworkHelper(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val context: Context,
    private val preferences: NetworkPreferences,
) {

    private val androidCookieJar = AndroidCookieJar()

    actual val cookieJar: ManagedCookieJar = androidCookieJar

    actual val client: OkHttpClient by lazy {
        createBaseClientBuilder(
            cacheDir = context.cacheDir,
            cookieJar = androidCookieJar,
            preferences = preferences,
            defaultUserAgentProvider = ::defaultUserAgentProvider,
        )
            .addInterceptor(
                CloudflareInterceptor(context, androidCookieJar, scope, ::defaultUserAgentProvider),
            )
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
