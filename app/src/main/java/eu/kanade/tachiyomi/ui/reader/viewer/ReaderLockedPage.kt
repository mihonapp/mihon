package eu.kanade.tachiyomi.ui.reader.viewer

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import eu.kanade.presentation.reader.ReaderLockedChapter
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.LockedPage

@Composable
fun ReaderLockedPage(
    page: LockedPage,
    activity: ReaderActivity,
    onButtonPressChange: ((pressed: Boolean) -> Unit)? = null,
) {
    val status by page.statusFlow.collectAsState()
    val url = remember(page) { activity.viewModel.getChapterUrl(page.chapter) }
    ReaderLockedChapter(
        chapter = page.chapter.chapter,
        status = status,
        onLoad = { activity.viewModel.loadLockedChapter(page) },
        onOpenInWebView = url?.let { { activity.openInWebView(it) } },
        modifier = Modifier.fillMaxSize(),
        onButtonPressChange = onButtonPressChange,
    )
}

@SuppressLint("ViewConstructor")
open class ReaderLockedPageView(
    context: Context,
    private val activity: ReaderActivity,
    private val onButtonPressChange: ((pressed: Boolean) -> Unit)? = null,
) : AbstractComposeView(context) {

    private var page by mutableStateOf<LockedPage?>(null)

    fun bind(page: LockedPage) {
        this.page = page
    }

    @Composable
    override fun Content() {
        val page = page ?: return
        ReaderThemedContent(context) {
            ReaderLockedPage(page, activity, onButtonPressChange)
        }
    }
}
