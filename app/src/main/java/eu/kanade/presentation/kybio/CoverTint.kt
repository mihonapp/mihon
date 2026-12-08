package eu.kanade.presentation.kybio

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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.domain.discover.coverPalette
import mihon.domain.discover.dominantVividColor

private const val SAMPLE_SIZE = 64
private const val COLOR_FADE_MILLIS = 600

data class TintColors(val tint: Color, val accent: Color, val onAccent: Color)

/**
 * Colors taken from the cover loaded from [coverModel], falling back to the theme for colorless or missing
 * covers.
 */
@Composable
fun rememberTintColors(coverModel: Any?): TintColors {
    val context = LocalContext.current
    val coverColor by produceState<Int?>(initialValue = null, coverModel) {
        value = coverModel?.let { loadCoverColor(context, it) }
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

private suspend fun loadCoverColor(context: android.content.Context, model: Any): Int? {
    val request = ImageRequest.Builder(context)
        .data(model)
        .size(SAMPLE_SIZE)
        // Hardware bitmaps can't be read back pixel by pixel.
        .allowHardware(false)
        .build()
    val result = context.imageLoader.execute(request) as? SuccessResult ?: return null

    return withContext(Dispatchers.Default) {
        val bitmap = result.image.toBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        dominantVividColor(pixels)
    }
}
