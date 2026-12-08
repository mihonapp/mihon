package com.ryko.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anisync.android.data.AppSettings
import com.anisync.android.data.WhatsNewStore
import com.anisync.android.data.account.AccountManager
import com.anisync.android.data.account.AccountStore
import com.anisync.android.data.network.RateLimitMonitor
import com.anisync.android.data.network.ApiErrorMessages
import com.anisync.android.presentation.components.alert.ToastManager
import com.anisync.android.domain.LinkPreviewProvider
import com.ryko.app.data.anilist.AniListTokenStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bridges Ryko's encrypted AniList session into AniSync's social data layer.
 *
 * Ryko remains the owner of OAuth and token storage. AniSync receives the same token through its
 * own AccountManager so its existing repositories, mutations, follow state and profile screens
 * continue to use the account architecture they were written for.
 */
@HiltViewModel
class RykoSocialSessionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accountManager: AccountManager,
    private val accountStore: AccountStore,
    val appSettings: AppSettings,
    val toastManager: ToastManager,
    val whatsNewStore: WhatsNewStore,
    val rateLimitMonitor: RateLimitMonitor,
    // Construction registers AniSync's localized API-error mapper used by safeApiCall.
    val apiErrorMessages: ApiErrorMessages,
    val linkPreviewProvider: LinkPreviewProvider,
) : ViewModel() {

    private val _sessionReady = MutableStateFlow(false)
    val sessionReady = _sessionReady.asStateFlow()

    private val _sessionAvailable = MutableStateFlow(false)
    val sessionAvailable = _sessionAvailable.asStateFlow()

    private var syncJob: Job? = null

    /** Re-check on resume so a token saved after OAuth is picked up without restarting Ryko. */
    @Synchronized
    fun syncFromRyko() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            _sessionReady.value = false
            _sessionAvailable.value = false
            try {
                val rykoToken = withContext(Dispatchers.IO) {
                    AniListTokenStore.read(context)
                }

                if (!rykoToken.isNullOrBlank()) {
                    val activeToken = withContext(Dispatchers.IO) {
                        accountStore.activeToken()
                    }
                    if (activeToken != rykoToken) {
                        val result = accountManager.addAccount(rykoToken, 0L)
                        val accepted = result is AccountManager.AddResult.Success
                        _sessionAvailable.value = accepted
                        if (!accepted) accountManager.logoutActive()
                    } else {
                        _sessionAvailable.value = true
                    }
                } else {
                    // Ryko owns sign-in. Never resurrect a previously bridged AniSync token after
                    // the user signs out of Ryko.
                    accountManager.logoutActive()
                    _sessionAvailable.value = false
                }
            } catch (_: Exception) {
                accountManager.logoutActive()
                _sessionAvailable.value = false
            } finally {
                _sessionReady.value = true
            }
        }
    }
}
