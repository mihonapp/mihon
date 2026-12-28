package mihon.core.translation

import android.graphics.Bitmap

/** An [image] with a translation, which goes over the text it's for on a page that's [pageWidth] wide. */
class TranslatedArea(val image: Bitmap, val left: Int, val top: Int, val pageWidth: Int)

/**
 * A page to translate. [decode] returns it the way it's shown, or null if it can't be translated. That's turned by
 * [rotation] degrees from the way it's read. The [id] is the same each time the page is translated.
 */
class PageImage(val id: Any, val rotation: Int = 0, val decode: () -> Bitmap?)
