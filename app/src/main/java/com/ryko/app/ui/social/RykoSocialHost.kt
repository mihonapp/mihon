package com.ryko.app.ui.social

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anisync.android.integration.RykoSocialScreen
import com.ryko.app.ui.RykoSocialSessionViewModel

/**
 * Hosts AniSync's complete native Feed/Forum experience inside Ryko.
 *
 * Ryko remains the owner of the OAuth token. The session bridge synchronizes that
 * token into the social data layer before any AniSync Feed/Forum ViewModel is created.
 */
@Composable
fun RykoSocialHost(
    onConnectAniList: () -> Unit,
    initialTab: Int = 0,
    showTabs: Boolean = true,
    initialDestination: Any? = null,
) {
    val session = hiltViewModel<RykoSocialSessionViewModel>()
    val sessionReady by session.sessionReady.collectAsStateWithLifecycle()
    val sessionAvailable by session.sessionAvailable.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, session) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) session.syncFromRyko()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    RykoSocialScreen(
        appSettings = session.appSettings,
        toastManager = session.toastManager,
        whatsNewStore = session.whatsNewStore,
        rateLimitMonitor = session.rateLimitMonitor,
        linkPreviewProvider = session.linkPreviewProvider,
        sessionReady = sessionReady,
        sessionAvailable = sessionAvailable,
        onConnectAniList = onConnectAniList,
        showTabs = showTabs,
        initialTab = initialTab,
        initialDestination = initialDestination,
    )
}
