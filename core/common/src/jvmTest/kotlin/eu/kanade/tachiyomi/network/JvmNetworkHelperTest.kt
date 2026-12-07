package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.network.interceptor.CloudflareChallengeException
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.dnsoverhttps.DnsOverHttps
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

class JvmNetworkHelperTest {

    @Test
    fun `JvmCookieJar persists and reloads cookies including imported cf_clearance`(@TempDir tempDir: File) {
        val cookieFile = File(tempDir, "cookies.json").toOkioPath()
        val url = "https://manga.example.com/chapters".toHttpUrl()

        val jar = JvmCookieJar(storagePath = cookieFile)
        jar.addCookie(url, "cf_clearance=desktop-token-123; Path=/; Secure; HttpOnly").shouldBeTrue()
        jar.addCookie("https://manga.example.com", "session_id=xyz; Path=/").shouldBeTrue()

        val loaded = jar.loadForRequest(url)
        loaded shouldHaveSize 2
        loaded.first { it.name == "cf_clearance" }.value shouldBe "desktop-token-123"

        val reloadedJar = JvmCookieJar(storagePath = cookieFile)
        val reloaded = reloadedJar.loadForRequest(url)
        reloaded shouldHaveSize 2
        reloaded.first { it.name == "cf_clearance" }.value shouldBe "desktop-token-123"
        reloaded.first { it.name == "session_id" }.value shouldBe "xyz"

        reloadedJar.remove(url, listOf("session_id")) shouldBe 1
        reloadedJar.get(url).map { it.name } shouldBe listOf("cf_clearance")

        reloadedJar.clear()
        reloadedJar.get(url).shouldBeEmpty()
        JvmCookieJar(storagePath = cookieFile).get(url).shouldBeEmpty()
    }

    @Test
    fun `NetworkHelper builds OkHttpClient with UserAgentInterceptor, DoH, and rateLimit on JVM`(
        @TempDir tempDir: File,
    ) {
        val preferences = NetworkPreferences(
            preferenceStore = InMemoryPreferenceStore(),
            isDebugBuild = false,
        )
        preferences.dohProvider.set(PREF_DOH_CLOUDFLARE)

        val helper = NetworkHelper(
            cacheDir = tempDir,
            preferences = preferences,
        )

        helper.defaultUserAgentProvider() shouldContain "Windows NT"
        helper.client.interceptors.any { it is UserAgentInterceptor }.shouldBeTrue()
        helper.client.interceptors.any { it is CloudflareInterceptor }.shouldBeTrue()
        helper.client.dns.shouldBeInstanceOf<DnsOverHttps>()

        var capturedUserAgent: String? = null
        val testClient = helper.client.newBuilder()
            .rateLimit(permits = 2, period = 50.milliseconds)
            .addInterceptor(
                Interceptor { chain ->
                    capturedUserAgent = chain.request().header("User-Agent")
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("ok".toResponseBody("text/plain".toMediaType()))
                        .build()
                },
            )
            .build()

        repeat(2) {
            testClient.newCall(Request.Builder().url("https://example.com/test").build()).execute().use { response ->
                response.code shouldBe 200
            }
        }
        capturedUserAgent shouldBe helper.defaultUserAgentProvider()
    }

    @Test
    fun `CloudflareInterceptor throws CloudflareChallengeException on 403 challenge`() {
        val targetUrl = "https://protected.example.com/manga/1"
        val client = OkHttpClient.Builder()
            .addInterceptor(CloudflareInterceptor())
            .addInterceptor(
                Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(403)
                        .message("Forbidden")
                        .header("Server", "cloudflare")
                        .header("cf-mitigated", "challenge")
                        .body("<html>Just a moment...</html>".toResponseBody("text/html".toMediaType()))
                        .build()
                },
            )
            .build()

        val exception = shouldThrow<CloudflareChallengeException> {
            client.newCall(Request.Builder().url(targetUrl).build()).execute()
        }
        exception.url shouldBe targetUrl
        exception.message shouldContain targetUrl
    }

    @Test
    fun `CloudflareInterceptor passes through non-challenge 403 responses`() {
        val client = OkHttpClient.Builder()
            .addInterceptor(CloudflareInterceptor())
            .addInterceptor(
                Interceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(403)
                        .message("Forbidden")
                        .header("Server", "cloudflare")
                        .body("Access denied".toResponseBody("text/plain".toMediaType()))
                        .build()
                },
            )
            .build()

        client.newCall(Request.Builder().url("https://example.com/private").build()).execute().use { response ->
            response.code shouldBe 403
        }
    }
}
