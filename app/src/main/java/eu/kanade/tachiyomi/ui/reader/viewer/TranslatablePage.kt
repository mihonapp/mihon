package eu.kanade.tachiyomi.ui.reader.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.davemorrissey.labs.subscaleview.decoder.Decoder
import com.davemorrissey.labs.subscaleview.provider.InputProvider
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import mihon.core.translation.PageImage
import okio.Buffer
import okio.ByteString

/**
 * What a page view shows of [image], which it turned by [rotation] degrees, for translating it.
 */
fun pageImageOf(context: Context, image: ByteString, rotation: Int, cropBorders: Boolean): PageImage {
    return PageImage(id = image.sha256() to cropBorders, rotation = rotation) {
        // The view's own decoder, for the borders to be cropped in the same place
        val decoder = Decoder(cropBorders)
        try {
            val size = decoder.init(context, InputProvider { Buffer().write(image).inputStream() })
            decoder.decodeRegion(Rect(0, 0, size.x, size.y), 1).toEditable()
        } finally {
            decoder.recycle()
        }
    }
}

/**
 * Shows the translations of [page] on its [view], for as long as the settings ask for any. Doesn't return, as they can
 * change at any time.
 */
suspend fun ReaderActivity.showTranslations(
    page: ReaderPage,
    view: ReaderPageImageView,
    image: ByteString,
    rotation: Int,
    cropBorders: Boolean,
) {
    settingsViewModel.pageTranslation.collectLatest { (model) ->
        view.clearTranslations()
        if (model == null) return@collectLatest
        val pageImage = withContext(Dispatchers.Default) { pageImageOf(view.context, image, rotation, cropBorders) }
        viewModel.translate(page, pageImage, model).collect(view::addTranslation)
    }
}

private fun Bitmap.toEditable(): Bitmap {
    return if (isMutable && config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, true)
}
