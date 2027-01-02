package mihon.core.archive

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

class PdfReader(private val file: ParcelFileDescriptor) : Closeable {
    private val renderer = try {
        PdfRenderer(file)
    } catch (e: Throwable) {
        file.close()
        throw e
    }

    val pageCount: Int
        get() = renderer.pageCount

    @Synchronized
    fun renderPage(index: Int): InputStream {
        val page = renderer.openPage(index)
        try {
            val scale = MAX_PAGE_SIZE.toFloat() / max(page.width, page.height).coerceAtLeast(1)
            val width = (page.width * scale).roundToInt().coerceAtLeast(1)
            val height = (page.height * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val output = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
                return ByteArrayInputStream(output.toByteArray())
            } finally {
                bitmap.recycle()
            }
        } finally {
            page.close()
        }
    }

    @Synchronized
    override fun close() {
        try {
            renderer.close()
        } finally {
            file.close()
        }
    }

    private companion object {
        const val MAX_PAGE_SIZE = 2048
        const val JPEG_QUALITY = 90
    }
}
