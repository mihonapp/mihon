package mihon.domain.auth.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import logcat.LogPriority
import mihon.domain.auth.model.Auth
import tachiyomi.core.common.util.system.logcat
import java.security.SecureRandom
import kotlin.io.encoding.Base64

@Inject
@SingleIn(AppScope::class)
class AuthManager(
    private val authPreferences: AuthPreferences,
) {

    fun getOAuthUrl(auth: Auth.OAuth): String {
        val state = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            .encode(ByteArray(16).also(SecureRandom()::nextBytes))
        authPreferences.oAuthState(auth.id).set(state)
        return auth.getOAuthUrl(state)
    }

    suspend fun onOAuthCallback(auth: Auth.OAuth, data: Map<String, String>) {
        val statePreference = authPreferences.oAuthState(auth.id)
        val state = statePreference.get()
        if (state.isEmpty() || data["state"] != state) {
            logcat(LogPriority.WARN) { "Received wrong OAuth state" }
            return
        }
        statePreference.delete()
        auth.onOAuthCallback(data)
    }
}
