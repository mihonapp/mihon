package eu.kanade.tachiyomi.ui.reader.viewer.bubble

/**
 * Both areas are in pixels of the whole page image, before its borders are cropped.
 */
data class SpeechBubble(
    val bounds: PixelArea,
    val textBounds: PixelArea,
)
