package eu.kanade.tachiyomi.ui.reader.model

import eu.kanade.tachiyomi.source.model.Page
import java.io.InputStream

open class ReaderPage(
    @Suppress("OVERRIDE_DEPRECATION")
    override val index: Int,
    url: String = "",
    imageUrl: String? = null,
    musicKey: String? = null,
    var stream: (() -> InputStream)? = null,
) : Page(url, imageUrl, musicKey) {

    val number: Int
        get() = index + 1

    open lateinit var chapter: ReaderChapter

    /** Opens the music of a page read from an archive, which the player can't reach by [musicKey]. */
    var musicStream: (() -> InputStream)? = null

    /** Set by a viewer before the download; filled during [Page.State.DownloadImage]. */
    @Volatile
    var downloadStream: DownloadStream? = null
}
