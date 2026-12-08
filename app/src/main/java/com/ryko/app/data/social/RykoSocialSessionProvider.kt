package com.ryko.app.data.social

import android.content.Context
import com.anisync.android.data.account.AccountManager
import com.anisync.android.data.account.AccountStore
import com.ryko.app.data.anilist.AniListTokenStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SocialSessionState {
    data object ReadySignedOut : SocialSessionState
    data object ReadySignedIn : SocialSessionState
    data object Unavailable : SocialSessionState
}

fun interface RykoTokenSource {
    fun readToken(): String?
}

interface SocialAccountGateway {
    suspend fun activate(token: String): Boolean
    fun logoutActive()
    fun activeToken(): String?
}

/**
 * Keeps AniSync's account session aligned with Ryko's encrypted AniList login.
 * Raw tokens stay inside the data layer and are never exposed to UI state.
 */
@Singleton
class RykoSocialSessionProvider @Inject constructor(
    private val tokenSource: RykoTokenSource,
    private val accounts: SocialAccountGateway,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<SocialSessionState>(SocialSessionState.Unavailable)
    val state: StateFlow<SocialSessionState> = _state.asStateFlow()

    suspend fun refreshFromRyko(): SocialSessionState = mutex.withLock {
        val result = try {
            val token = withContext(Dispatchers.IO) { tokenSource.readToken() }
                ?.takeIf { it.isNotBlank() }

            if (token == null) {
                withContext(Dispatchers.IO) { accounts.logoutActive() }
                SocialSessionState.ReadySignedOut
            } else {
                val activeToken = withContext(Dispatchers.IO) { accounts.activeToken() }
                if (activeToken == token) {
                    SocialSessionState.ReadySignedIn
                } else if (accounts.activate(token)) {
                    SocialSessionState.ReadySignedIn
                } else {
                    withContext(Dispatchers.IO) { accounts.logoutActive() }
                    SocialSessionState.Unavailable
                }
            }
        } catch (_: Exception) {
            runCatching { withContext(Dispatchers.IO) { accounts.logoutActive() } }
            SocialSessionState.Unavailable
        }
        _state.value = result
        result
    }
}

@Singleton
class AndroidRykoTokenSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : RykoTokenSource {
    override fun readToken(): String? = AniListTokenStore.read(context)
}

@Singleton
class AniSyncSocialAccountGateway @Inject constructor(
    private val accountManager: AccountManager,
    private val accountStore: AccountStore,
) : SocialAccountGateway {
    override suspend fun activate(token: String): Boolean =
        accountManager.addAccount(token, 0L) is AccountManager.AddResult.Success

    override fun logoutActive() = accountManager.logoutActive()

    override fun activeToken(): String? = accountStore.activeToken()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RykoSocialSessionModule {
    @Binds
    @Singleton
    abstract fun bindRykoTokenSource(implementation: AndroidRykoTokenSource): RykoTokenSource

    @Binds
    @Singleton
    abstract fun bindSocialAccountGateway(implementation: AniSyncSocialAccountGateway): SocialAccountGateway
}
