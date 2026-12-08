package mihon.desktop.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.desktop.ui.theme.coverPalette
import mihon.desktop.ui.theme.dominantVividColor

private const val SAMPLE_SIZE = 64
private const val COLOR_FADE_MILLIS = 600

data class TintColors(val tint: Color, val accent: Color, val onAccent: Color)

/** Colors taken from the cover at [coverUrl], falling back to the theme for colorless or missing covers. */
@Composable
fun rememberTintColors(coverUrl: String?): TintColors {
    val coverColor by produceState<Int?>(initialValue = null, coverUrl) {
        value = coverUrl?.takeIf { it.isNotBlank() }?.let { loadCoverColor(it) }
    }
    val scheme = MaterialTheme.colorScheme
    val darkTheme = scheme.background.luminance() < 0.5f
    val palette = coverColor?.let { coverPalette(it, darkTheme) }

    val tint by animateColorAsState(
        targetValue = palette?.let { Color(it.tint) } ?: scheme.surfaceContainerHigh,
        animationSpec = tween(COLOR_FADE_MILLIS),
    )
    val accent by animateColorAsState(
        targetValue = palette?.let { Color(it.accent) } ?: scheme.primary,
        animationSpec = tween(COLOR_FADE_MILLIS),
    )
    val onAccent = palette?.let { Color(it.onAccent) } ?: scheme.onPrimary
    return TintColors(tint, accent, onAccent)
}

/** Paints [tint] at the top, fading into the theme background. */
@Composable
fun Modifier.tintedBackground(tint: Color): Modifier {
    val background = MaterialTheme.colorScheme.background
    return drawBehind {
        drawRect(background)
        drawRect(
            Brush.verticalGradient(
                0f to tint,
                0.55f to lerp(tint, background, 0.6f),
                1f to background,
                endY = 600.dp.toPx(),
            ),
        )
    }
}

private suspend fun loadCoverColor(url: String): Int? = withContext(Dispatchers.IO) {
    val context = PlatformContext.INSTANCE
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(SAMPLE_SIZE)
        .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
        ?: return@withContext null

    val bitmap = result.image.toBitmap().asComposeImageBitmap()
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.readPixels(pixels)
    dominantVividColor(pixels)
}
