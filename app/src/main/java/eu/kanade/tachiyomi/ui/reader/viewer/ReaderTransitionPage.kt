package eu.kanade.tachiyomi.ui.reader.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.reader.ChapterTransition
import eu.kanade.presentation.reader.reportPress
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import mihon.feature.comments.ChapterCommentsPreview
import mihon.feature.comments.CommentsLoader
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ReaderTransitionPage(
    transition: ChapterTransition,
    downloadState: TransitionDownloadState?,
    onRetry: (ReaderChapter) -> Unit,
    onButtonPressChange: (pressed: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    statusPadding: PaddingValues = PaddingValues(),
    sidePadding: Dp = 0.dp,
    comments: CommentsLoader? = null,
    onOpenComments: () -> Unit = {},
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Before the chapter is done with, as a site puts its comments under the last page.
        if (comments != null && transition is ChapterTransition.Next) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                ChapterCommentsPreview(
                    loader = comments,
                    chapter = transition.from.chapter,
                    onOpen = onOpenComments,
                    modifier = Modifier
                        .padding(horizontal = MaterialTheme.padding.medium)
                        .padding(bottom = MaterialTheme.padding.large)
                        .reportPress(onButtonPressChange),
                )
            }
        }
        // The page's own margins, which the comments above run wider than.
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = sidePadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (downloadState != null) {
                CompositionLocalProvider(
                    LocalTextStyle provides MaterialTheme.typography.bodySmall,
                    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                ) {
                    ChapterTransition(
                        transition,
                        downloadState.currChapterDownloaded,
                        downloadState.goingToChapterDownloaded,
                    )
                }
            }

            val toChapter = transition.to ?: return@Column
            val state by toChapter.stateFlow.collectAsState()
            when (val state = state) {
                is ReaderChapter.State.Loading -> Column(
                    modifier = Modifier.padding(statusPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(MR.strings.transition_pages_loading),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is ReaderChapter.State.Error -> Column(
                    modifier = Modifier.padding(statusPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(MR.strings.transition_pages_error, state.error.message ?: ""),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = { onRetry(toChapter) },
                        modifier = Modifier.reportPress(onButtonPressChange),
                    ) {
                        Text(stringResource(MR.strings.action_retry))
                    }
                }
                is ReaderChapter.State.Wait, is ReaderChapter.State.Loaded -> {}
            }
        }
    }
}
