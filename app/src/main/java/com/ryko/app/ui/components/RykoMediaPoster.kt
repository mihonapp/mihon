package com.ryko.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import coil3.compose.AsyncImage

/**
 * Shared media artwork component. Uses the application's singleton Coil ImageLoader,
 * so memory/disk caching and crossfade behavior stay consistent across the app.
 */
@Composable
fun RykoMediaPoster(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest)
    AsyncImage(
        model = url?.takeIf { it.isNotBlank() },
        contentDescription = contentDescription,
        modifier = modifier.clip(RoundedCornerShape(12.dp)),
        contentScale = contentScale,
        placeholder = placeholder,
        error = placeholder,
        fallback = placeholder,
    )
}
