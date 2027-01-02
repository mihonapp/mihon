package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.graphics.Rect

/**
 * Both areas are in pixels of the whole page image, before its borders are cropped.
 */
data class SpeechBubble(
    val bounds: Rect,
    val textBounds: Rect,
)
