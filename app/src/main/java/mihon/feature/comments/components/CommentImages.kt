package mihon.feature.comments.components

import android.content.Context
import android.os.Build
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.clickableNoIndication

/**
 * Pictures in a comment, at the size a browser would show them, with GIFs moving. A tap opens one
 * full screen.
 *
 * Asked for with the site as Referer, as picture hosts commonly refuse anyone else.
 */
@Composable
internal fun CommentImages(urls: List<String>, referer: String?, modifier: Modifier = Modifier) {
    var viewing by remember { mutableStateOf<String?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        urls.forEach { url ->
            CommentMedia(
                url = url,
                referer = referer,
                bounds = MAX_SIZE,
                modifier = Modifier
                    .heightIn(max = MAX_SIZE.height)
                    .widthIn(max = MAX_SIZE.width)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { viewing = url },
            )
        }
    }
    viewing?.let { CommentMediaDialog(it, referer, onDismissRequest = { viewing = null }) }
}

/** A picture full screen: pinch to zoom, tap to leave. */
@Composable
internal fun CommentMediaDialog(url: String, referer: String?, onDismissRequest: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, MAX_SCALE)
        offset = if (scale > 1f) offset + pan else Offset.Zero
    }
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SCRIM)
                .clickableNoIndication(onClick = onDismissRequest),
            contentAlignment = Alignment.Center,
        ) {
            CommentMedia(
                url = url,
                referer = referer,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                    .transformable(state),
            )
            IconButton(
                onClick = onDismissRequest,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(8.dp),
            ) {
                Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_close), tint = Color.White)
            }
        }
    }
}

/**
 * @param bounds sizes the picture one dp to an image pixel within these bounds, as a browser would.
 * Without it the picture fills [modifier].
 */
@Composable
private fun CommentMedia(url: String, referer: String?, modifier: Modifier, bounds: DpSize? = null) {
    // GIF pickers mostly hand out short videos now, which no image decoder reads.
    if (VIDEO.containsMatchIn(url.substringBefore('?'))) {
        AndroidView(
            factory = { context ->
                VideoView(context).apply {
                    setOnPreparedListener { player ->
                        player.setVolume(0f, 0f)
                        player.isLooping = true
                        start()
                    }
                    setOnErrorListener { _, _, _ -> true }
                    setVideoURI(url.toUri(), referer?.let { mapOf("Referer" to it) })
                }
            },
            onRelease = { it.stopPlayback() },
            modifier = modifier,
        )
        return
    }
    val context = LocalContext.current
    var size by remember(url) { mutableStateOf<DpSize?>(null) }
    AsyncImage(
        model = remember(url, referer) {
            ImageRequest.Builder(context)
                .data(url)
                .apply { referer?.let { httpHeaders(NetworkHeaders.Builder().set("Referer", it).build()) } }
                .build()
        },
        imageLoader = animatedImageLoader(context),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        onSuccess = { state ->
            if (bounds != null) {
                val width = state.result.image.width.toFloat()
                val height = state.result.image.height.toFloat()
                val scale = minOf(1f, bounds.width.value / width, bounds.height.value / height)
                size = DpSize((width * scale).dp, (height * scale).dp)
            }
        },
        modifier = modifier.then(size?.let { Modifier.size(it) } ?: Modifier),
    )
}

private var animatedLoader: ImageLoader? = null

/** The app's loader, with an animated decoder for the GIFs the app's own decoder declines. */
private fun animatedImageLoader(context: Context): ImageLoader {
    animatedLoader?.let { return it }
    val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        AnimatedImageDecoder.Factory()
    } else {
        GifDecoder.Factory()
    }
    return SingletonImageLoader.get(context).newBuilder()
        .components { add(decoder) }
        .build()
        .also { animatedLoader = it }
}

private val VIDEO = Regex("""\.(mp4|webm)$""", RegexOption.IGNORE_CASE)
private val MAX_SIZE = DpSize(320.dp, 240.dp)
private val SCRIM = Color(0xE6000000)
private const val MAX_SCALE = 8f
