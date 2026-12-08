package com.ryko.app.data.social

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RykoSocialSessionProviderTest {

    @Test
    fun `missing Ryko token logs out the bridged social account`() = runBlocking {
        val accounts = FakeSocialAccountGateway(activeToken = "stale-token")
        val provider = RykoSocialSessionProvider(
            tokenSource = FakeRykoTokenSource(null),
            accounts = accounts,
        )

        val state = provider.refreshFromRyko()

        assertEquals(SocialSessionState.ReadySignedOut, state)
        assertEquals(1, accounts.logoutCalls)
        assertFalse(provider.state.value is SocialSessionState.ReadySignedIn)
    }

    @Test
    fun `matching token keeps the active social account`() = runBlocking {
        val accounts = FakeSocialAccountGateway(activeToken = "current-token")
        val provider = RykoSocialSessionProvider(
            tokenSource = FakeRykoTokenSource("current-token"),
            accounts = accounts,
        )

        val state = provider.refreshFromRyko()

        assertEquals(SocialSessionState.ReadySignedIn, state)
        assertEquals(0, accounts.addCalls)
        assertEquals(0, accounts.logoutCalls)
    }

    @Test
    fun `changed token activates the Ryko account in social services`() = runBlocking {
        val accounts = FakeSocialAccountGateway(activeToken = "old-token")
        val provider = RykoSocialSessionProvider(
            tokenSource = FakeRykoTokenSource("new-token"),
            accounts = accounts,
        )

        val state = provider.refreshFromRyko()

        assertEquals(SocialSessionState.ReadySignedIn, state)
        assertEquals(listOf("new-token"), accounts.addedTokens)
        assertTrue(accounts.activeToken == "new-token")
    }

    @Test
    fun `failed account activation reports unavailable and clears stale account`() = runBlocking {
        val accounts = FakeSocialAccountGateway(
            activeToken = "old-token",
            activationSucceeds = false,
        )
        val provider = RykoSocialSessionProvider(
            tokenSource = FakeRykoTokenSource("new-token"),
            accounts = accounts,
        )

        val state = provider.refreshFromRyko()

        assertEquals(SocialSessionState.Unavailable, state)
        assertEquals(1, accounts.logoutCalls)
    }

    private class FakeRykoTokenSource(
        private val token: String?,
    ) : RykoTokenSource {
        override fun readToken(): String? = token
    }

    private class FakeSocialAccountGateway(
        var activeToken: String?,
        private val activationSucceeds: Boolean = true,
    ) : SocialAccountGateway {
        var addCalls = 0
        var logoutCalls = 0
        val addedTokens = mutableListOf<String>()

        override suspend fun activate(token: String): Boolean {
            addCalls++
            addedTokens += token
            if (activationSucceeds) activeToken = token
            return activationSucceeds
        }

        override fun logoutActive() {
            logoutCalls++
            activeToken = null
        }

        override fun activeToken(): String? = activeToken
    }
}
