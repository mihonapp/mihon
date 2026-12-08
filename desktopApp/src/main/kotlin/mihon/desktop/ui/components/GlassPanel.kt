package mihon.desktop.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect

private val CORNER = 24.dp
private val BLUR = 16.dp

/** Frosted glass: whatever is drawn behind shows through, blurred, inside a light rim. */
@Composable
fun Modifier.glassPanel(): Modifier {
    val tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
    val sheen = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val rim = Brush.verticalGradient(
        listOf(
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f),
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        ),
    )

    return drawWithCache {
        val corner = CORNER.toPx()
        val outline = RRect.makeLTRB(0f, 0f, size.width, size.height, corner)
        val bounds = Rect.makeWH(size.width, size.height)
        val blur = ImageFilter.makeBlur(BLUR.toPx(), BLUR.toPx(), FilterTileMode.CLAMP)

        onDrawBehind {
            drawIntoCanvas { canvas ->
                // Compose has no backdrop blur, Skia does: a layer that starts as a blurred copy of what is below.
                val skia = canvas.nativeCanvas as Canvas
                skia.save()
                skia.clipRRect(outline, true)
                skia.saveLayer(Canvas.SaveLayerRec(bounds = bounds, backdrop = blur))
                skia.restore()
                skia.restore()
            }
            drawRoundRect(tint, cornerRadius = CornerRadius(corner))
            drawRoundRect(
                Brush.verticalGradient(listOf(sheen, sheen.copy(alpha = 0f))),
                cornerRadius = CornerRadius(corner),
            )
        }
    }.border(1.dp, rim, RoundedCornerShape(CORNER))
}
