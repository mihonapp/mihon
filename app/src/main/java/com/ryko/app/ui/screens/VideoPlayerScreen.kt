package com.ryko.app.ui.screens

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Locale

private fun youtubePlayerHtml(videoId: String): String {
    val safeId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
    return """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
          <style>
            html, body, #player { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
          </style>
        </head>
        <body>
          <div id="player"></div>
          <script>
            var player;
            function onYouTubeIframeAPIReady() {
              player = new YT.Player('player', {
                width:'100%', height:'100%', videoId:'$safeId',
                playerVars:{
                  autoplay:0, controls:0, enablejsapi:1, playsinline:1,
                  rel:0, fs:1, disablekb:0, origin:'https://ryko.app'
                },
                events:{
                  onReady:function(){ RykoBridge.onReady(); },
                  onStateChange:function(e){ RykoBridge.onState(e.data); },
                  onError:function(e){ RykoBridge.onError(e.data); }
                }
              });
              window.setInterval(function(){
                if(player && player.getCurrentTime && player.getDuration) {
                  RykoBridge.onProgress(player.getCurrentTime(), player.getDuration());
                }
              }, 500);
            }
            function rykoPlay(){ if(player) player.playVideo(); }
            function rykoPause(){ if(player) player.pauseVideo(); }
            function rykoSeek(seconds){ if(player) player.seekTo(seconds, true); }
            function rykoMute(muted){ if(!player) return; if(muted) player.mute(); else player.unMute(); }
            var tag=document.createElement('script');
            tag.src='https://www.youtube.com/iframe_api';
            document.head.appendChild(tag);
          </script>
        </body>
        </html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VideoPlayerScreen(videoId: String, title: String, subtitle: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var playerState by remember { mutableIntStateOf(-1) }
    var currentTime by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var errorCode by remember { mutableIntStateOf(0) }

    val bridge = remember {
        object {
            private val main = Handler(Looper.getMainLooper())
            @JavascriptInterface fun onReady() { main.post { ready = true } }
            @JavascriptInterface fun onState(state: Int) { main.post { playerState = state } }
            @JavascriptInterface fun onError(code: Int) { main.post { errorCode = code } }
            @JavascriptInterface fun onProgress(time: Float, total: Float) {
                main.post {
                    if (!dragging) currentTime = time.coerceAtLeast(0f)
                    duration = total.coerceAtLeast(0f)
                }
            }
        }
    }

    DisposableEffect(webView) {
        val active = webView
        onDispose {
            active?.apply {
                stopLoading()
                removeJavascriptInterface("RykoBridge")
                destroy()
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("Now playing", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("YouTube embedded player", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp))) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webView = this
                        setBackgroundColor(android.graphics.Color.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        addJavascriptInterface(bridge, "RykoBridge")
                        loadDataWithBaseURL("https://ryko.app", youtubePlayerHtml(videoId), "text/html", "UTF-8", null)
                    }
                },
            )
        }
        if (!ready && errorCode == 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(strokeWidth = 3.dp)
                Text("Loading YouTube player…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (errorCode != 0) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text("This video cannot be embedded here (YouTube error $errorCode). Try another video.",
                    Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ready && playerState == 3) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Buffering…", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (!ready) LinearProgressIndicator(Modifier.fillMaxWidth())
                Slider(
                    value = currentTime.coerceIn(0f, duration.takeIf { it > 0f } ?: 1f),
                    onValueChange = { currentTime = it; dragging = true },
                    onValueChangeFinished = {
                        webView?.evaluateJavascript("rykoSeek($currentTime)", null)
                        dragging = false
                    },
                    valueRange = 0f..(duration.takeIf { it > 0f } ?: 1f),
                    enabled = ready && duration > 0f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatVideoTime(currentTime), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatVideoTime(duration), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = ready, onClick = {
                        webView?.evaluateJavascript("rykoSeek(Math.max(0,player.getCurrentTime()-10))", null)
                    }) { Icon(Icons.Filled.Replay10, contentDescription = "Back 10 seconds") }
                    FilledIconButton(enabled = ready, onClick = {
                        if (playerState == 1) webView?.evaluateJavascript("rykoPause()", null)
                        else webView?.evaluateJavascript("rykoPlay()", null)
                    }) {
                        Icon(if (playerState == 1) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playerState == 1) "Pause" else "Play")
                    }
                    IconButton(enabled = ready, onClick = {
                        webView?.evaluateJavascript("rykoSeek(Math.min(player.getDuration(),player.getCurrentTime()+10))", null)
                    }) { Icon(Icons.Filled.Forward10, contentDescription = "Forward 10 seconds") }
                    IconButton(enabled = ready, onClick = {
                        muted = !muted
                        webView?.evaluateJavascript("rykoMute($muted)", null)
                    }) {
                        Icon(if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            contentDescription = if (muted) "Unmute" else "Mute")
                    }
                }
                Text(
                    when {
                        errorCode != 0 -> "Playback unavailable"
                        !ready -> "Connecting to YouTube"
                        playerState == 1 -> "Playing"
                        playerState == 2 -> "Paused"
                        playerState == 3 -> "Buffering"
                        playerState == 0 -> "Finished"
                        else -> "Ready to play"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatVideoTime(seconds: Float): String {
    val total = seconds.toInt().coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%d:%02d", total / 60, total % 60)
}
