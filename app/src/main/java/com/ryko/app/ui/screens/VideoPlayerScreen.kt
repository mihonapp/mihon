package com.ryko.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.utils.loadOrCueVideo
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniMedia

private fun recommendationYouTubeId(rawUrl: String?): String? {
    if (rawUrl.isNullOrBlank()) return null
    return runCatching {
        val uri = android.net.Uri.parse(rawUrl)
        val host = uri.host.orEmpty().lowercase()
        val id = when {
            host == "youtu.be" -> uri.pathSegments.firstOrNull()
            host.endsWith("youtube.com") -> uri.getQueryParameter("v")
                ?: uri.pathSegments.let { parts ->
                    val index = parts.indexOfFirst { it == "embed" || it == "shorts" || it == "live" }
                    if (index >= 0) parts.getOrNull(index + 1) else null
                }
            else -> null
        }
        id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }.getOrNull()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VideoPlayerScreen(
    videoId: String,
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onVideoClick: (videoId: String, title: String, subtitle: String) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var playerView by remember { mutableStateOf<YouTubePlayerView?>(null) }
    var youTubePlayer by remember { mutableStateOf<YouTubePlayer?>(null) }
    var playerReady by remember { mutableStateOf(false) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var playbackState by remember { mutableStateOf("Preparing player") }
    var recommendations by remember { mutableStateOf<List<AniMedia>>(emptyList()) }
    var recommendationsLoading by remember { mutableStateOf(true) }

    LaunchedEffect(youTubePlayer, videoId) {
        youTubePlayer?.loadOrCueVideo(lifecycleOwner.lifecycle, videoId, 0f)
    }

    LaunchedEffect(videoId) {
        recommendationsLoading = true
        recommendations = try {
            AniListClient.discover("ANIME", "TRENDING_DESC")
                .filter { recommendationYouTubeId(it.trailerUrl) != null }
                .filter { recommendationYouTubeId(it.trailerUrl) != videoId }
                .take(12)
        } catch (_: Exception) {
            emptyList()
        }
        recommendationsLoading = false
    }

    DisposableEffect(lifecycleOwner, playerView, activity) {
        val activeView = playerView
        onDispose {
            val decor = activity?.window?.decorView as? ViewGroup
            activeView?.let { view ->
                lifecycleOwner.lifecycle.removeObserver(view)
                view.release()
            }
            // The fullscreen view is owned by the library and is removed by its listener.
            decor?.let { /* keep the host decor reference scoped to this screen */ }
            playerView = null
            youTubePlayer = null
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("Now playing", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Ryko video player", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More options")
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(28.dp)),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    YouTubePlayerView(ctx).apply {
                        enableAutomaticInitialization = false
                        lifecycleOwner.lifecycle.addObserver(this)
                        val options = IFramePlayerOptions.Builder(ctx)
                            .controls(1)
                            .fullscreen(1)
                            .autoplay(0)
                            .build()
                        val listener = object : AbstractYouTubePlayerListener() {
                            override fun onReady(player: YouTubePlayer) {
                                youTubePlayer = player
                                playerReady = true
                                playerError = null
                                playbackState = "Ready"
                            }

                            override fun onStateChange(
                                youTubePlayer: YouTubePlayer,
                                state: PlayerConstants.PlayerState,
                            ) {
                                playbackState = when (state) {
                                    PlayerConstants.PlayerState.PLAYING -> "Playing"
                                    PlayerConstants.PlayerState.PAUSED -> "Paused"
                                    PlayerConstants.PlayerState.BUFFERING -> "Buffering"
                                    PlayerConstants.PlayerState.ENDED -> "Finished"
                                    PlayerConstants.PlayerState.VIDEO_CUED -> "Ready to play"
                                    else -> "Connecting"
                                }
                            }

                            override fun onError(
                                youTubePlayer: YouTubePlayer,
                                error: PlayerConstants.PlayerError,
                            ) {
                                playerError = "YouTube couldn't play this video ($error)."
                                playbackState = "Playback unavailable"
                            }
                        }
                        initialize(listener, options)
                        addFullscreenListener(object : FullscreenListener {
                            private var fullscreenView: View? = null
                            override fun onEnterFullscreen(
                                fullscreenView: View,
                                exitFullscreen: () -> Unit,
                            ) {
                                val decor = activity?.window?.decorView as? ViewGroup ?: return
                                (fullscreenView.parent as? ViewGroup)?.removeView(fullscreenView)
                                decor.addView(
                                    fullscreenView,
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    ),
                                )
                                this.fullscreenView = fullscreenView
                            }

                            override fun onExitFullscreen() {
                                val decor = activity?.window?.decorView as? ViewGroup ?: return
                                this.fullscreenView?.let { decor.removeView(it) }
                                this.fullscreenView = null
                            }
                        })
                        playerView = this
                    }
                },
            )
        }

        if (!playerReady && playerError == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LoadingIndicator()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Preparing video", style = MaterialTheme.typography.titleSmall)
                    Text("Connecting to YouTube…", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        playerError?.let { message ->
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Text(
                    message,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AssistChip(
                onClick = { },
                label = { Text(playbackState) },
                leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to videos")
            }
            Text("Video details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.ChatBubbleOutline, contentDescription = null)
                    Text("Comments", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    AssistChip(onClick = { }, label = { Text("COMING SOON") })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier.height(40.dp).aspectRatio(1f)
                            .clip(RoundedCornerShape(50)).padding(0.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("R", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Box(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Text("Commenting coming soon…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "Comments are coming soon to Ryko.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Up next", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            when {
                recommendationsLoading -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LoadingIndicator()
                        Text("Finding videos for you…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                recommendations.isEmpty() -> {
                    Text("No suggested videos are available right now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> recommendations.forEach { media ->
                    val suggestedId = recommendationYouTubeId(media.trailerUrl)
                    if (suggestedId != null) {
                        Card(
                            onClick = {
                                val detail = listOf(media.format, media.year).filter { it.isNotBlank() }.joinToString(" · ")
                                onVideoClick(suggestedId, media.title, detail)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = media.cover,
                                    contentDescription = media.title,
                                    modifier = Modifier.weight(0.9f).aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                                Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(media.title, style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold, maxLines = 2)
                                    Text(
                                        listOf(media.format, media.year.toString(), "Anime trailer")
                                            .filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                    )
                                }
                                Icon(Icons.Filled.MoreVert, contentDescription = "More video options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
