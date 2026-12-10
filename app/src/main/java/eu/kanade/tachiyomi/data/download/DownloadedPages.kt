package eu.kanade.tachiyomi.data.download

import com.hippo.unifile.UniFile
import java.util.Locale

/** Shared naming rules for page images stored by the downloader. */
object DownloadedPages {

    /** Returns the file name prefix of a page, e.g. "001". */
    fun filePrefix(pageNumber: Int, pageCount: Int): String {
        val digits = pageCount.toString().length.coerceAtLeast(3)
        return "%0${digits}d".format(Locale.ENGLISH, pageNumber)
    }

    /** Checks if [fileName] is a finished image of the page with [prefix]. */
    fun isPageFile(fileName: String, prefix: String, includeSplit: Boolean = true): Boolean =
        !fileName.endsWith(".tmp") && (
            fileName.startsWith("$prefix.") ||
                (includeSplit && fileName.startsWith("${prefix}__001."))
            )

    /** Finds the finished image of a page in [dir]. */
    fun find(dir: UniFile, prefix: String, includeSplit: Boolean = true): UniFile? =
        dir.listFiles()?.firstOrNull {
            isPageFile(it.name ?: return@firstOrNull false, prefix, includeSplit)
        }
}
