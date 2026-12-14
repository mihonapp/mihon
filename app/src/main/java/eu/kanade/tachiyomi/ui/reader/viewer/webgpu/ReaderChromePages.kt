package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import ca.mpreg.webgpuviewer.viewer.ComposePageSize
import ca.mpreg.webgpuviewer.viewer.ImagePage
import eu.kanade.presentation.reader.ChapterTransition
import eu.kanade.presentation.reader.ReaderError
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderThemedContent
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.feature.comments.ChapterCommentsPreview
import tachiyomi.presentation.core.components.CombinedCircularProgressIndicator
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.source.local.isLocal

/** The side padding `PagerTransitionHolder` gave the same transition view. */
private const val TRANSITION_SIDE_PADDING = 64

/** The padding `WebtoonTransitionHolder` gave it, which took only the height it needed. */
private const val STRIP_TRANSITION_SIDE_PADDING = 32
private const val STRIP_TRANSITION_VERTICAL_PADDING = 128
private const val STRIP_COMMENTS_TOP_PADDING = 32

/** How much of the viewport `WebtoonPageHolder` gave its error layout. */
private const val STRIP_ERROR_HEIGHT_FRACTION = 0.8f

/** The top margin `WebtoonPageHolder` gave its spinner, as a fraction of the viewport. */
private const val STRIP_PROGRESS_TOP_FRACTION = 0.25f

/**
 * The reader's own chapter and page chrome, as composables, in the reader's theme.
 *
 * Built on the reader background, which is fixed for the page's life: a theme change rebuilds every
 * page (see [WebGpuViewer]'s image property listener).
 */
abstract class ReaderComposePage(
    protected val viewer: WebGpuViewer,
    size: ComposePageSize = ComposePageSize.Auto,
) : ImagePage.Compose(size, viewer.readerBackgroundColor()) {

    /**
     * The theme goes on here because the library's page knows nothing of the app's colours.
     */
    @Composable
    final override fun BoxScope.Content() {
        ReaderThemedContent(viewer.readerThemedContext) { PageContent() }
    }

    @Composable
    protected abstract fun PageContent()
}

/**
 * A page that failed to load or decode, with the pager's error layout: the message, Retry, and
 * Open in WebView for an image that came off the web.
 */
class ErrorPage internal constructor(
    viewer: WebGpuViewer,
    private val viewerPage: WebGpuViewer.ViewerReaderPage?,
    private val error: Throwable?,
) : ReaderComposePage(
    viewer,
    // WebtoonPageHolder gave its error layout less than a screen, so the page below shows through.
    if (viewer is WebGpuViewerContinuous) ComposePageSize.Wrap else ComposePageSize.Auto,
) {

    @Composable
    override fun PageContent() {
        val context = LocalContext.current
        // As the pager's own error layout: only offered for an image that came off the web.
        val imageUrl = viewerPage?.page?.imageUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
        val strip = if (viewer is WebGpuViewerContinuous) {
            Modifier.fillMaxHeight(STRIP_ERROR_HEIGHT_FRACTION).wrapContentHeight()
        } else {
            Modifier
        }

        ReaderError(
            modifier = strip,
            message = with(context) { error?.formattedMessage },
            onRetry = { viewerPage?.let { viewer.retryLoad(it) } },
            onOpenInWebView = imageUrl?.let {
                {
                    val sourceId = viewer.activity.viewModel.manga?.source
                    context.startActivity(WebViewActivity.newIntent(context, it, sourceId))
                }
            },
        )
    }
}

/** A page still downloading: the reader's progress ring. */
class ProgressPage(viewer: WebGpuViewer) : ReaderComposePage(viewer) {
    init {
        isPlaceholder = true
    }

    /**
     * 0 to 1. On the page, not in the composition, which is dropped when the page goes out of
     * reach. Written from the loader's collector; snapshot state takes writes from any thread.
     */
    var progress: Float
        get() = progressState
        set(value) {
            progressState = value.fastCoerceIn(0f, 1f)
        }

    private var progressState by mutableFloatStateOf(0f)

    @Composable
    override fun PageContent() {
        if (viewer !is WebGpuViewerContinuous) {
            CombinedCircularProgressIndicator(progress = { progress })
            return
        }
        // WebtoonPageHolder centred its spinner below a quarter-height top margin, which puts it
        // at five eighths of the slot rather than halfway down.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = maxHeight * STRIP_PROGRESS_TOP_FRACTION),
                contentAlignment = Alignment.Center,
            ) {
                CombinedCircularProgressIndicator(progress = { progress })
            }
        }
    }
}

/** The page between two chapters, or before the first and after the last. */
class TransitionPage(
    viewer: WebGpuViewer,
    val prevChapter: ReaderChapter?,
    val nextChapter: ReaderChapter?,
) : ReaderComposePage(viewer, ComposePageSize.Wrap) {

    /** As the pager and webtoon adapters framed it: leaving [prevChapter] for [nextChapter]. */
    private val transition: ChapterTransition? = when {
        prevChapter != null -> ChapterTransition.Next(prevChapter, nextChapter)
        nextChapter != null -> ChapterTransition.Prev(nextChapter, null)
        else -> null
    }

    @Composable
    override fun PageContent() {
        val transition = transition ?: return
        val goingToChapterDownloaded by produceState(false, transition) {
            value = withContext(Dispatchers.IO) { isDownloaded(transition) }
        }

        CompositionLocalProvider(
            LocalTextStyle provides MaterialTheme.typography.bodySmall,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        ) {
            val comments = viewer.activity.viewModel.state.value.comments
                ?.takeIf { transition is ChapterTransition.Next }
            // The padding the holder each viewer used to inflate this into gave it.
            val strip = viewer is WebGpuViewerContinuous
            val padding = if (strip) {
                Modifier.padding(
                    // Comments carry on from the last page rather than after a gap.
                    top = if (comments != null) STRIP_COMMENTS_TOP_PADDING.dp else STRIP_TRANSITION_VERTICAL_PADDING.dp,
                    bottom = STRIP_TRANSITION_VERTICAL_PADDING.dp,
                )
            } else {
                Modifier
            }
            val sidePadding = if (strip) STRIP_TRANSITION_SIDE_PADDING.dp else TRANSITION_SIDE_PADDING.dp
            Column(modifier = padding.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (comments != null) {
                    ChapterCommentsPreview(
                        loader = comments,
                        chapter = transition.from.chapter,
                        onOpen = viewer.activity.viewModel::openCommentsDialog,
                        modifier = Modifier
                            .padding(horizontal = MaterialTheme.padding.medium)
                            .padding(bottom = MaterialTheme.padding.large),
                    )
                }
                // The page's own margins, which the comments above run wider than.
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = sidePadding)) {
                    ChapterTransition(
                        transition = transition,
                        currChapterDownloaded = transition.from.pageLoader?.isLocal == true,
                        goingToChapterDownloaded = goingToChapterDownloaded,
                    )
                }
            }
        }
    }

    /** `ReaderTransitionView.bind`'s answer, which reads the disk. */
    private suspend fun isDownloaded(transition: ChapterTransition): Boolean {
        val manga = viewer.activity.viewModel.manga ?: return false
        if (manga.isLocal()) return true
        val chapter = transition.to?.chapter ?: return false
        val source = viewer.activity.viewModel.source ?: return false
        return viewer.downloadManager.isChapterDownloadedOnDisk(
            chapterName = chapter.name,
            chapterScanlator = chapter.scanlator,
            chapterUrl = chapter.url,
            mangaTitle = manga.title,
            source = source,
        )
    }
}
