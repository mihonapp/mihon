package mihon.feature.comments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.domain.chapter.model.toSChapter
import mihon.feature.comments.components.CommentPreviewItem
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowRight
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.presentation.core.util.secondaryItemAlpha

/**
 * The best comments on [chapter], before its end. A tap anywhere on it opens the comments sheet on
 * that chapter, whichever one the reader has moved on to.
 *
 * Says nothing while they load, fail or turn out empty: the sheet is where those belong. A chapter
 * whose comments weren't fetched ahead gets the one line that asks for them.
 */
@Composable
fun ChapterCommentsPreview(
    loader: CommentsLoader,
    chapter: Chapter,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview by remember(loader, chapter.url) { loader.preview(chapter.url) }.collectAsState(null)
    val state = preview ?: return
    val showAvatars by loader.preferences.showCommentAvatars.collectAsState()
    val hideSpoilers by loader.preferences.hideCommentSpoilers.collectAsState()
    val top = remember(state.roots) {
        state.roots
            .filterNot { it.deleted || it.body.isBlank() }
            .sortedWith(CommentSort.TOP.comparator)
            .take(COUNT)
    }
    val requested = state.loaded || state.loading || state.error != null
    if (requested && top.isEmpty()) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box {
            Column(modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium, vertical = 4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = if (top.isEmpty()) 12.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (top.isEmpty()) {
                            stringResource(MR.strings.comments)
                        } else {
                            countLines(state).joinToString(" · ")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .secondaryItemAlpha(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                if (top.isEmpty()) MR.strings.comments_load else MR.strings.comments_view_all,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Icon(
                            imageVector = MaterialSymbols.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                top.forEachIndexed { index, comment ->
                    CommentPreviewItem(
                        comment = comment,
                        sourceName = loader.sourceName(comment),
                        showAvatar = showAvatars,
                        hideSpoilers = hideSpoilers,
                        referer = loader.siteOf(comment)?.let(::origin),
                        ruled = index < top.lastIndex,
                    )
                }
            }
            // One button over the whole card, pictures included, so nothing in it acts on its own.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(role = Role.Button) {
                        loader.setChapter(chapter.toSChapter(), load = false)
                        onOpen()
                    },
            )
        }
    }
}

private const val COUNT = 3
