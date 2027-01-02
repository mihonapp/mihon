package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.graphics.Rect

/**
 * @property bounds in pixels of the whole page image, before its borders are cropped.
 */
data class SpeechBubble(
    val bounds: Rect,
    val translation: String,
)

/** Stands in for bubble detection and translation: one bubble in the upper right of every page. */
fun fakeSpeechBubbles(imageWidth: Int, imageHeight: Int): List<SpeechBubble> {
    val bounds = Rect(
        (imageWidth * 0.5f).toInt(),
        (imageHeight * 0.1f).toInt(),
        (imageWidth * 0.9f).toInt(),
        (imageHeight * 0.25f).toInt(),
    )
    return listOf(SpeechBubble(bounds, "This is a fake translation of the speech bubble."))
}
