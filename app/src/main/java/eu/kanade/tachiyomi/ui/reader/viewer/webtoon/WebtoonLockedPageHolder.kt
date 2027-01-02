package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import android.view.ViewGroup.LayoutParams
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import eu.kanade.tachiyomi.ui.reader.model.LockedPage
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderLockedPageView

class WebtoonLockedPageHolder(
    private val view: ReaderLockedPageView,
    viewer: WebtoonViewer,
) : WebtoonBaseHolder(view, viewer) {

    fun bind(page: LockedPage) {
        view.layoutParams = LayoutParams(MATCH_PARENT, viewer.recycler.height)
        view.bind(page)
    }
}
