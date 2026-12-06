package eu.kanade.tachiyomi.ui.reader.viewer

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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer

private const val MIN_FRAME_MILLIS = 10

/** Streams one AVIF frame at a time; the native decoder loops the file itself. */
internal class AnimatedAvifDrawable(
    bytes: ByteArray,
    private val scope: CoroutineScope,
) : Drawable(), Animatable {

    // One decode slot: native decode and decoder.close() must never overlap.
    private val decodeDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val decoder: ImageDecoder
    private val bitmap: Bitmap
    private val pixels: ByteBuffer
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var firstDuration = MIN_FRAME_MILLIS
    private var shownAt = 0L
    private var showFor = MIN_FRAME_MILLIS.toLong()
    private var startedOnce = false
    private var running = false
    private var closed = false
    private var generation = 0
    private var job: Job? = null

    init {
        val input = ByteArrayInputStream(bytes)
        decoder = try {
            ImageDecoder.open(input)
        } finally {
            input.close()
        }
        val first = decoder.decodeNext()
        firstDuration = first.duration.coerceAtLeast(MIN_FRAME_MILLIS)
        val bytesPerPixel = if (decoder.isHdr) 8 else 4
        pixels = ByteBuffer.allocate(first.width * first.height * bytesPerPixel)
        pixels.clear()
        first.copyTo(pixels)
        first.close()
        pixels.flip()
        bitmap = createBitmap(
            first.width,
            first.height,
            if (decoder.isHdr) Bitmap.Config.RGBA_F16 else Bitmap.Config.ARGB_8888,
        )
        bitmap.copyPixelsFromBuffer(pixels.duplicate())
        shownAt = SystemClock.uptimeMillis()
        showFor = firstDuration.toLong()
    }

    override fun draw(canvas: Canvas) {
        if (!closed) canvas.drawBitmap(bitmap, null, bounds, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.UNKNOWN

    override fun getIntrinsicWidth(): Int = bitmap.width

    override fun getIntrinsicHeight(): Int = bitmap.height

    override fun start() {
        if (running || closed) return
        running = true
        if (startedOnce) shownAt = SystemClock.uptimeMillis()
        startedOnce = true
        schedule()
    }

    /** Stops scheduling without releasing the decoder, so a detached view can resume. */
    fun pause() {
        if (!running) return
        running = false
        generation++
        job?.cancel()
        job = null
        unscheduleSelf(tick)
    }

    override fun stop() {
        if (closed) return
        closed = true
        pause()
        // Queued behind any decode already running on this dispatcher.
        scope.launch(decodeDispatcher) { decoder.close() }
    }

    override fun isRunning(): Boolean = running

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (!visible) {
            pause()
        } else if (restart && !running) {
            start()
        }
        return changed
    }

    private fun schedule() {
        scheduleSelf(tick, shownAt + showFor)
    }

    private val tick = Runnable {
        if (!running || closed) return@Runnable
        val mine = ++generation
        job = scope.launch(decodeDispatcher) {
            if (closed) return@launch
            val frame = try {
                decoder.decodeNext()
            } catch (_: Throwable) {
                withContext(Dispatchers.Main.immediate) {
                    if (mine == generation && running) stop()
                }
                return@launch
            }
            val duration = frame.duration.coerceAtLeast(MIN_FRAME_MILLIS)
            if (!currentCoroutineContext().isActive) {
                frame.close()
                return@launch
            }
            pixels.clear()
            try {
                frame.copyTo(pixels)
            } finally {
                frame.close()
            }
            pixels.flip()
            withContext(Dispatchers.Main.immediate) {
                if (!running || closed || mine != generation) return@withContext
                bitmap.copyPixelsFromBuffer(pixels.duplicate())
                invalidateSelf()
                val now = SystemClock.uptimeMillis()
                val due = shownAt + showFor
                shownAt = if (now - due > showFor) now else due
                showFor = duration.toLong()
                schedule()
            }
        }
    }
}
