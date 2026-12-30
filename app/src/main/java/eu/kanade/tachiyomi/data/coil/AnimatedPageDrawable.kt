package eu.kanade.tachiyomi.data.coil

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import androidx.core.graphics.createBitmap
import ca.mpreg.imagedecoder.ImageDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

/**
 * Plays an animation Android can't, such as AVIF, decoding each frame as it comes due since all of them
 * at once wouldn't fit in memory. Takes over [decoder], which [close] frees.
 */
class AnimatedPageDrawable(private val decoder: ImageDecoder) : Drawable(), Animatable, AutoCloseable {

    private val scope = CoroutineScope(Dispatchers.Default)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val drawn = Channel<Unit>(Channel.CONFLATED)

    private var job: Job? = null
    private var duration: Int
    private var shown: Bitmap

    // Written while [shown] is on screen, then swapped with it
    private var next: Bitmap

    init {
        val config = if (decoder.isHdr) Bitmap.Config.RGBA_F16 else Bitmap.Config.ARGB_8888
        decoder.decodeNext().use { frame ->
            shown = createBitmap(frame.width, frame.height, config)
            next = createBitmap(frame.width, frame.height, config)
            shown.copyPixelsFromBuffer(frame.image)
            duration = frame.duration
        }
    }

    override fun start() {
        if (isRunning) return
        val previous = job
        job = scope.launch {
            // Stopping doesn't interrupt a frame being decoded
            previous?.join()
            try {
                play()
            } catch (e: ImageDecoder.DecodeException) {
                logcat(LogPriority.ERROR, e) { "Stopped an animated page" }
            } catch (e: OutOfMemoryError) {
                logcat(LogPriority.WARN) { "Animated page ran out of memory" }
            }
        }
    }

    private suspend fun play() {
        while (decoder.hasNext) {
            val shownAt = SystemClock.uptimeMillis()
            val nextDuration = decoder.decodeNext().use { frame ->
                next.copyPixelsFromBuffer(frame.image)
                frame.duration
            }
            delay(shownAt + duration - SystemClock.uptimeMillis())
            withContext(Dispatchers.Main) {
                shown = next.also { next = shown }
                duration = nextDuration
                val _ = drawn.tryReceive()
                invalidateSelf()
            }
            // Pages kept ready off screen aren't drawn, so they wait here instead of decoding
            drawn.receive()
        }
    }

    override fun stop() {
        job?.cancel()
    }

    override fun isRunning(): Boolean = job?.isActive == true

    override fun close() {
        val previous = job
        stop()
        val _ = scope.launch {
            previous?.join()
            decoder.close()
        }
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        if (visible) start() else stop()
        return super.setVisible(visible, restart)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawBitmap(shown, null, bounds, paint)
        val _ = drawn.trySend(Unit)
    }

    override fun getIntrinsicWidth(): Int = shown.width

    override fun getIntrinsicHeight(): Int = shown.height

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
