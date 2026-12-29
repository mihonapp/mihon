package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import eu.kanade.tachiyomi.ui.reader.model.ChapterJoinGap

class WebtoonGapHolder(
    val layout: LinearLayout,
    viewer: WebtoonViewer,
) : WebtoonBaseHolder(layout, viewer) {

    init {
        layout.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0)
    }

    fun bind(gap: ChapterJoinGap) {
        layout.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, gap.heightPx)
    }
}
