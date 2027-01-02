package eu.kanade.tachiyomi.ui.reader.model

import kotlin.math.min

class LockedPage(override var chapter: ReaderChapter) : ReaderPage(0) {

    val current: ReaderPage
        get() = chapter.pages?.let { it[min(chapter.requestedPage, it.lastIndex)] } ?: this
}
