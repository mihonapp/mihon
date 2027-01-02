// Adapted from https://github.com/mihonapp/subsampling-scale-image-view
// Copyright 2018 David Morrissey and contributors, Apache-2.0

package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.graphics.Point
import ca.mpreg.imagedecoder.ImageDecoder
import com.davemorrissey.labs.subscaleview.CropBorders
import kotlin.math.ceil
import kotlin.math.sqrt

// Has to match the view's own decoder, or the origin is off
private const val BORDER_PIXELS = 4_000_000.0

/**
 * Where the image view starts showing the image of [decoder] when it crops borders. The view keeps this to itself,
 * so it is found again the same way.
 */
fun findCropOrigin(decoder: ImageDecoder): Point {
    if (decoder.isHdr) return Point()

    val pixels = decoder.width.toDouble() * decoder.height
    val sample = ceil(sqrt(pixels / BORDER_PIXELS)).toInt().coerceAtLeast(1)
    val (left, top, width, height) = decoder.decode(null, sample).use { frame ->
        CropBorders.findCropBorders(frame.toByteArray(), frame.width, frame.height)
    }
    if (width <= 0 || height <= 0) return Point()

    val slack = if (sample > 1) 1 else 0
    return Point(
        (left - slack).coerceAtLeast(0) * sample,
        (top - slack).coerceAtLeast(0) * sample,
    )
}
