package com.ryko.app.data.social

import android.content.Context
import com.ryko.app.data.anilist.AniListTokenStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

/**
 * Reads Ryko's encrypted AniList token as the single source of truth for social authentication.
 *
 * This provider deliberately does not create or synchronize a second account session. Ryko's
 * social repositories read the same token when they perform authenticated AniList operations.
 */
@Singleton
class RykoSocialSessionProvider @Inject constructor(
    private val tokenSource: RykoTokenSource,
) {
    private val mutex = Mutex()

    suspend fun refreshFromRyko(): SocialSessionState = mutex.withLock {
        try {
            val token = withContext(Dispatchers.IO) { tokenSource.readToken() }
            if (token.isNullOrBlank()) SocialSessionState.ReadySignedOut
            else SocialSessionState.ReadySignedIn
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            SocialSessionState.Unavailable
        }
    }
}

@Singleton
class AndroidRykoTokenSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : RykoTokenSource {
    override fun readToken(): String? = AniListTokenStore.read(context)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RykoSocialSessionModule {
    @Binds
    @Singleton
    abstract fun bindRykoTokenSource(implementation: AndroidRykoTokenSource): RykoTokenSource
}
