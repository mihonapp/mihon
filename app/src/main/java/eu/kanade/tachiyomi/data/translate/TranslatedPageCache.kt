package eu.kanade.tachiyomi.data.translate

import android.content.Context
import android.graphics.Bitmap
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import java.io.File

/**
 * On-disk cache of translated pages, keyed by chapter and page index. The reader
 * viewers substitute these files for the original page image when auto-translate
 * is on, so reading continues in the normal pager/webtoon flow.
 */
object TranslatedPageCache {

    fun fileFor(context: Context, page: ReaderPage): File {
        val chapterId = page.chapter.chapter.id
        val index = page.chapter.pages?.indexOf(page)?.takeIf { it >= 0 }
            ?: page.number.toInt()
        val dir = File(File(context.cacheDir, "translation"), chapterId.toString())
        return File(dir, "$index.png")
    }

    fun fileIfExists(context: Context, page: ReaderPage): File? =
        fileFor(context, page).takeIf { it.exists() }

    fun save(context: Context, page: ReaderPage, bitmap: Bitmap) {
        val file = fileFor(context, page)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(file)
    }
}
