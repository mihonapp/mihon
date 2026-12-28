package mihon.core.translation

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.core.graphics.blue
import androidx.core.graphics.green
import androidx.core.graphics.red
import androidx.core.graphics.scale
import java.nio.FloatBuffer

internal fun Bitmap.crop(box: Box, rotation: Float = 0f): Bitmap {
    val matrix = Matrix().apply { setRotate(rotation) }
    return Bitmap.createBitmap(this, box.left, box.top, box.width, box.height, matrix, true)
}

internal fun Bitmap.rotate(degrees: Int): Bitmap {
    return if (degrees == 0) this else crop(Box(0, 0, width, height), degrees.toFloat())
}

/** Places this, which shows [area] of [page], where that ends up when the page is turned by [rotation] degrees. */
internal fun Bitmap.placedLike(area: Box, page: Bitmap, rotation: Int): TranslatedArea {
    return when (rotation) {
        90 -> TranslatedArea(this, left = page.height - area.bottom, top = area.left, pageWidth = page.height)
        -90 -> TranslatedArea(this, left = area.top, top = page.width - area.right, pageWidth = page.height)
        else -> TranslatedArea(this, left = area.left, top = area.top, pageWidth = page.width)
    }
}

/**
 * Scales in halves first, as filtering only blends neighbouring pixels and would skip the others.
 */
internal fun Bitmap.scaleSmoothly(targetWidth: Int, targetHeight: Int): Bitmap {
    var scaled = this
    while (scaled.width >= targetWidth * 2 && scaled.height >= targetHeight * 2) {
        scaled = scaled.scale(scaled.width / 2, scaled.height / 2)
    }
    return scaled.scale(targetWidth, targetHeight)
}

internal fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

/**
 * Writes this to [target] the way the models take images, one color after another and most with blue first. [transform] gets
 * the value from 0 to 255 and the index of its color.
 */
internal inline fun Bitmap.writeColors(
    target: FloatArray,
    targetWidth: Int = width,
    targetHeight: Int = height,
    isRedFirst: Boolean = false,
    transform: (value: Int, color: Int) -> Float,
) {
    val pixels = pixels()
    val colorSize = targetWidth * targetHeight
    for (y in 0..<height) {
        for (x in 0..<width) {
            val pixel = pixels[y * width + x]
            val index = y * targetWidth + x
            target[index] = transform(if (isRedFirst) pixel.red else pixel.blue, 0)
            target[colorSize + index] = transform(pixel.green, 1)
            target[colorSize * 2 + index] = transform(if (isRedFirst) pixel.blue else pixel.red, 2)
        }
    }
}

/**
 * Runs a model that takes a single image and passes its only output to [read].
 */
internal fun <T> OrtSession.runOnImage(
    environment: OrtEnvironment,
    image: FloatArray,
    width: Int,
    height: Int,
    read: (output: FloatBuffer, shape: LongArray) -> T,
): T {
    val shape = longArrayOf(1, 3, height.toLong(), width.toLong())
    return OnnxTensor.createTensor(environment, FloatBuffer.wrap(image), shape).use { input ->
        run(mapOf(inputNames.first() to input)).use { result ->
            val output = result[0] as OnnxTensor
            read(output.floatBuffer, output.info.shape)
        }
    }
}
