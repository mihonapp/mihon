package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.anisync.android.presentation.forum.ThreadDetailScreen
import com.anisync.android.presentation.forum.ThreadHandoffs
import com.ryko.app.ui.RykoSocialSessionViewModel

/**
 * Opens AniSync's original forum thread screen inside Ryko.
 *
 * The social account is reconciled with Ryko's AniList token before the
 * AniSync thread ViewModel is allowed to load, preventing a stale account
 * from being used for likes, replies, edits or other authenticated actions.
 */
@Composable
fun AniSyncForumThreadRoute(
    threadId: Int,
    onBack: () -> Unit,
    onUserClick: (String) -> Unit = {},
) {
    val socialSessionViewModel: RykoSocialSessionViewModel = hiltViewModel()
    val sessionReady by socialSessionViewModel.sessionReady.collectAsStateWithLifecycle()

    LaunchedEffect(socialSessionViewModel) {
        socialSessionViewModel.syncFromRyko()
    }

    if (!sessionReady) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val initialTitle = ThreadHandoffs.peek(threadId)?.title
        ?.takeIf { it.isNotBlank() }
        ?: "Discussion"

    ThreadDetailScreen(
        threadId = threadId,
        threadTitle = initialTitle,
        onBackClick = onBack,
        onUserClick = onUserClick,
    )
}
