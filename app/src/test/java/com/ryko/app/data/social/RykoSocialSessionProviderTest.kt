package com.ryko.app.data.social

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RykoSocialSessionProviderTest {

    @Test
    fun `missing Ryko token reports signed out`() {
        runBlocking {
            val provider = RykoSocialSessionProvider(FakeRykoTokenSource { null })

            assertEquals(SocialSessionState.ReadySignedOut, provider.refreshFromRyko())
        }
    }

    @Test
    fun `blank Ryko token reports signed out`() {
        runBlocking {
            val provider = RykoSocialSessionProvider(FakeRykoTokenSource { "  " })

            assertEquals(SocialSessionState.ReadySignedOut, provider.refreshFromRyko())
        }
    }

    @Test
    fun `available Ryko token reports signed in without creating another account session`() {
        runBlocking {
            val provider = RykoSocialSessionProvider(FakeRykoTokenSource { "current-token" })

            assertEquals(SocialSessionState.ReadySignedIn, provider.refreshFromRyko())
        }
    }

    @Test
    fun `token read failure reports unavailable`() {
        runBlocking {
            val provider = RykoSocialSessionProvider(
                FakeRykoTokenSource { error("keystore unavailable") }
            )

            assertEquals(SocialSessionState.Unavailable, provider.refreshFromRyko())
        }
    }

    @Test(expected = CancellationException::class)
    fun `cancellation is propagated`() {
        runBlocking {
            val provider = RykoSocialSessionProvider(
                FakeRykoTokenSource { throw CancellationException("cancelled") }
            )

            provider.refreshFromRyko()
        }
    }

    private class FakeRykoTokenSource(
        private val read: () -> String?,
    ) : RykoTokenSource {
        override fun readToken(): String? = read()
    }
}
