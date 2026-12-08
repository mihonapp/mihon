package com.ryko.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anisync.android.data.AppSettings
import com.anisync.android.data.WhatsNewStore
import com.anisync.android.data.network.RateLimitMonitor
import com.anisync.android.data.network.ApiErrorMessages
import com.anisync.android.presentation.components.alert.ToastManager
import com.anisync.android.domain.LinkPreviewProvider
import com.ryko.app.data.social.RykoSocialSessionProvider
import com.ryko.app.data.social.SocialSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI-facing lifecycle bridge for Ryko's single authoritative social session.
 * Token reconciliation and AniSync account operations live in RykoSocialSessionProvider.
 */
@HiltViewModel
class RykoSocialSessionViewModel @Inject constructor(
    private val sessionProvider: RykoSocialSessionProvider,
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
        // Publish the loading state before launching so a returning route cannot
        // briefly render AniSync with a stale account session.
        _sessionReady.value = false
        _sessionAvailable.value = false
        syncJob = viewModelScope.launch {
            try {
                _sessionAvailable.value =
                    sessionProvider.refreshFromRyko() == SocialSessionState.ReadySignedIn
            } finally {
                _sessionReady.value = true
            }
        }
    }
}
