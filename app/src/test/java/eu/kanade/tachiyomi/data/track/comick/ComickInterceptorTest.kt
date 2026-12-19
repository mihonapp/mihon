package eu.kanade.tachiyomi.data.track.comick

import eu.kanade.tachiyomi.data.track.comick.dto.ComickOAuth
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Clock

class ComickInterceptorTest {

    private val json = Json { ignoreUnknownKeys = true }

    /** Plays Comick: rotating single-use refresh tokens, and reusing one revokes the whole login. */
    private inner class FakeComick : Interceptor {
        var validAccessToken = "access-1"
        val validRefreshTokens = mutableSetOf("refresh-1")
        val usedRefreshTokens: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var tokenEndpointError: Int? = null
        var tokenEndpointThrows = false
        private var issued = 1

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (request.url.encodedPath.endsWith("/oauth2/token")) return token(request)

            val token = request.header("Authorization")?.removePrefix("Bearer ")
            return if (token == validAccessToken) respond(request, 200, "{}") else respond(request, 401, "{}")
        }

        private fun token(request: Request): Response = synchronized(this) {
            if (tokenEndpointThrows) throw IOException("Connection reset")
            tokenEndpointError?.let { return respond(request, it, """{"error":"server_error"}""") }

            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val refreshToken = body.substringAfter("refresh_token=").substringBefore("&")
            usedRefreshTokens += refreshToken
            if (!validRefreshTokens.remove(refreshToken)) {
                validRefreshTokens.clear()
                validAccessToken = ""
                return respond(request, 400, """{"error":"invalid_grant"}""")
            }

            issued++
            validAccessToken = "access-$issued"
            validRefreshTokens += "refresh-$issued"
            respond(
                request,
                200,
                """
                {"access_token":"access-$issued","token_type":"Bearer","expires_in":900,
                "expires_at":${inFifteenMinutes()},"refresh_token":"refresh-$issued","scope":"$SCOPE"}
                """.trimIndent(),
            )
        }
    }

    private val server = FakeComick()
    private var savedAuth: ComickOAuth? = null
    private val comick = mockk<Comick>(relaxed = true)
    private lateinit var interceptor: ComickInterceptor
    private val client by lazy {
        OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .addInterceptor(server)
            .build()
    }

    private fun login(expiresAt: Long) {
        savedAuth = ComickOAuth("access-1", expiresAt, "refresh-1", SCOPE)
        every { comick.restoreToken() } answers { savedAuth }
        every { comick.saveToken(any()) } answers { savedAuth = firstArg() }
        interceptor = ComickInterceptor(comick, json)
        every { comick.logout() } answers { interceptor.setAuth(null) }
    }

    private fun callApi(): Int {
        val request = Request.Builder().url("https://api.comick.dev/integrations/v1/me").build()
        return client.newCall(request).execute().use { it.code }
    }

    @Test
    fun `refreshes an expired token once and stores the rotated pair`() {
        login(expiresAt = 0)

        callApi() shouldBe 200
        callApi() shouldBe 200

        server.usedRefreshTokens shouldContainExactly listOf("refresh-1")
        savedAuth?.refreshToken shouldBe "refresh-2"
    }

    @Test
    fun `parallel requests with an expired token refresh only once`() {
        login(expiresAt = 0)
        val pool = Executors.newFixedThreadPool(8)

        val codes = (1..16).map { pool.submit<Int> { callApi() } }.map { it.get(10, TimeUnit.SECONDS) }
        pool.shutdown()

        codes.all { it == 200 } shouldBe true
        server.usedRefreshTokens shouldContainExactly listOf("refresh-1")
    }

    @Test
    fun `refreshes and retries once when a token is rejected before it expires`() {
        login(expiresAt = inFifteenMinutes())
        server.validAccessToken = "revoked"

        callApi() shouldBe 200
        server.usedRefreshTokens shouldContainExactly listOf("refresh-1")
    }

    @Test
    fun `logs out when the refresh token is no longer valid`() {
        login(expiresAt = 0)
        server.validRefreshTokens.clear()

        shouldThrow<IOException> { callApi() }.shouldBeInstanceOf<ComickLoginExpired>()
        verify(exactly = 1) { comick.logout() }
        savedAuth shouldBe null
        shouldThrow<IOException> { callApi() }.shouldBeInstanceOf<ComickNotAuthenticated>()
    }

    @Test
    fun `keeps the login when refreshing fails for a temporary reason`() {
        login(expiresAt = 0)

        server.tokenEndpointError = 503
        shouldThrow<IOException> { callApi() }.shouldBeInstanceOf<ComickTokenRefreshFailed>()
        server.tokenEndpointError = null
        server.tokenEndpointThrows = true
        shouldThrow<IOException> { callApi() }.shouldBeInstanceOf<ComickTokenRefreshFailed>()
        server.tokenEndpointThrows = false

        callApi() shouldBe 200
        verify(exactly = 0) { comick.logout() }
    }

    @Test
    fun `does not refresh again when the new token is rejected too`() {
        login(expiresAt = inFifteenMinutes())
        server.validAccessToken = "revoked"
        server.validRefreshTokens.clear()
        server.validRefreshTokens += "refresh-1"
        // Every token is rejected from now on, even freshly issued ones
        val rejectingClient = OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .addInterceptor { chain ->
                if (chain.request().url.encodedPath.endsWith("/oauth2/token")) {
                    server.intercept(chain)
                } else {
                    respond(chain.request(), 401, "{}")
                }
            }
            .build()

        val request = Request.Builder().url("https://api.comick.dev/integrations/v1/me").build()
        rejectingClient.newCall(request).execute().use { it.code } shouldBe 401
        server.usedRefreshTokens shouldContainExactly listOf("refresh-1")
    }

    private companion object {
        const val SCOPE = "library:read library:write offline_access"

        fun inFifteenMinutes() = Clock.System.now().epochSeconds + 900

        fun respond(request: Request, code: Int, body: String): Response = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }
}
