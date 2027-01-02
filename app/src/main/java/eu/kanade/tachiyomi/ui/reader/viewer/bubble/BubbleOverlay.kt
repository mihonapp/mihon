package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import ca.mpreg.imagedecoder.ImageDecoder
import java.io.InputStream

/**
 * The bubbles of a page, ready to draw.
 *
 * @property cropOrigin where the image the view shows starts in the whole page image.
 */
class PageBubbles(
    val cropOrigin: Point,
    val overlays: List<BubbleOverlay>,
)

/**
 * Shows the lettering of an English bubble in place of the text in a Japanese one, drawn in image pixels.
 *
 * @property bounds of the Japanese bubble, in the whole page image.
 */
class BubbleOverlay(
    val bounds: PixelArea,
    private val cover: Bitmap,
    private val coverArea: RectF,
    private val lettering: Bitmap,
    private val letteringArea: RectF,
) {
    var isShown = false

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Draws with the top left corner of the page image at the origin of [canvas]. */
    fun draw(canvas: Canvas) {
        canvas.drawBitmap(cover, null, coverArea, paint)
        canvas.drawBitmap(lettering, null, letteringArea, paint)
    }
}

/**
 * Finds the bubbles on a page that also exist in the English version of its chapter.
 *
 * @param image the image of the page at [pageIndex].
 * @param cropBorders whether the view shows the image with its borders cropped.
 */
suspend fun loadPageBubbles(
    image: InputStream,
    pageIndex: Int,
    englishChapter: EnglishChapter,
    cropBorders: Boolean,
    detector: SpeechBubbleDetector,
): PageBubbles? {
    return ImageDecoder.open(image).use { decoder ->
        val page = PageBitmap.decode(decoder)
        val englishPage = englishChapter.findPage(pageIndex, page.thumbnail()) ?: return null
        val overlays = createOverlays(page, detector.detect(page), englishPage, detector.detect(englishPage.image))
        if (overlays.isEmpty()) return null
        PageBubbles(
            cropOrigin = if (cropBorders) findCropOrigin(decoder) else Point(),
            overlays = overlays,
        )
    }
}

private fun createOverlays(
    page: PageBitmap,
    bubbles: List<SpeechBubble>,
    englishPage: EnglishPage,
    englishBubbles: List<SpeechBubble>,
): List<BubbleOverlay> {
    val english = englishPage.image
    val movedEnglishBounds = englishBubbles.map {
        englishPage.alignment.apply(it.bounds, english.width, english.height, page.width, page.height)
    }
    return pairAreas(bubbles.map { it.bounds }, movedEnglishBounds).map { (index, englishIndex) ->
        val bubble = bubbles[index]
        val englishBubble = englishBubbles[englishIndex]
        val cut = page.cut(bubble)
        val englishCut = english.cut(englishBubble)
        val lettering = coverText(englishCut).let { cover ->
            IntArray(cover.size) { if (cover[it] == 0) 0 else englishCut.pixels[it] }
        }
        BubbleOverlay(
            bounds = bubble.bounds,
            cover = coverText(cut).toBitmap(cut.width),
            coverArea = cut.area.toRectF(),
            lettering = lettering.toBitmap(englishCut.width),
            letteringArea = englishCut.area.toRectF().mapFrom(englishBubble.bounds, to = bubble.bounds),
        )
    }
}

private fun coverText(cut: BubbleCut) = coverText(cut.pixels, cut.width, cut.text)

private fun IntArray.toBitmap(width: Int): Bitmap {
    val height = size / width
    return createBitmap(width, height).also { it.setPixels(this, 0, width, 0, 0, width, height) }
}

private fun PixelArea.toRectF() = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

/** Moves and stretches this area the way that turns [from] into [to]. */
private fun RectF.mapFrom(from: PixelArea, to: PixelArea): RectF {
    val scaleX = to.width.toFloat() / from.width
    val scaleY = to.height.toFloat() / from.height
    return RectF(
        to.left + (left - from.left) * scaleX,
        to.top + (top - from.top) * scaleY,
        to.left + (right - from.left) * scaleX,
        to.top + (bottom - from.top) * scaleY,
    )
}
