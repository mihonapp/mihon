package eu.kanade.presentation.kybio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp

private val GlassShape = RoundedCornerShape(24.dp)

/**
 * The desktop app's frosted panel. Android can't blur what is drawn behind a composable, so a denser tint
 * stands in for the blur, inside the same light rim.
 */
@Composable
fun Modifier.glassPanel(): Modifier {
    val tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
    val sheen = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val rim = Brush.verticalGradient(
        listOf(
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f),
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        ),
    )
    return clip(GlassShape)
        .background(tint)
        .background(Brush.verticalGradient(listOf(sheen, sheen.copy(alpha = 0f))))
        .border(1.dp, rim, GlassShape)
}
