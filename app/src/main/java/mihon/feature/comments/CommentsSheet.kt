package mihon.feature.comments

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.RadioMenuItem
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.source.model.Comment
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.launch
import mihon.feature.comments.components.CommentItem
import mihon.feature.comments.components.CommentRepliesRow
import mihon.feature.comments.components.CommentThreadRow
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Sort
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Star
import mihon.icons.materialsymbols.rounded.UnfoldLess
import mihon.icons.materialsymbols.rounded.UnfoldMore
import mihon.icons.materialsymbols.roundedfilled.Star
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tachiyomi.core.common.preference.TriState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.TriStateItem
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.collectAsState
import java.text.NumberFormat

@Composable
fun CommentsSheet(
    loader: CommentsLoader,
    onDismissRequest: () -> Unit,
) {
    val state by loader.state.collectAsState()
    val showAvatars by loader.preferences.showCommentAvatars.collectAsState()
    val hideSpoilers by loader.preferences.hideCommentSpoilers.collectAsState()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(loader) { loader.open() }
    LaunchedEffect(state.focus, state.sort, state.kind, state.originFilter) { listState.scrollToItem(0) }

    // Closing something long brings its top back into view, if it went off the top of the list.
    fun scrollBackTo(id: String) {
        val index = loader.state.value.rows.indexOfFirst { it is CommentRow.Body && it.comment.id == id }
        if (index < 0) return
        val first = listState.firstVisibleItemIndex
        if (index < first || (index == first && listState.firstVisibleItemScrollOffset > 0)) {
            scope.launch { listState.animateScrollToItem(index) }
        }
    }

    fun toggleReplies(comment: Comment) {
        val closing = comment.id in loader.state.value.expandedReplies
        loader.toggleReplies(comment)
        if (closing) scrollBackTo(comment.id)
    }

    // Some sites guard themselves with a check only a person can pass; the WebView shares its cookies.
    fun openInWebView() {
        val url = loader.siteUrl() ?: return
        context.startActivity(WebViewActivity.newIntent(context, url, loader.sourceId, loader.sourceName))
    }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxHeight(0.9f)
                .navigationBarsPadding(),
        ) {
            CommentsHeader(
                state = state,
                onRefresh = loader::reload,
                onSetKind = loader::setKind,
                onSetOriginFilter = loader::setOriginFilter,
                onClearOriginFilter = loader::clearOriginFilter,
                onSetSort = loader::setSort,
                onCollapseAll = loader::collapseAll,
                onExpandAll = loader::expandAll,
                onClearFocus = { loader.focus(null) },
                onDismiss = onDismissRequest,
            )

            Box(modifier = Modifier.weight(1f)) {
                when {
                    state.error != null && state.rows.isEmpty() -> EmptyScreen(
                        message = with(context) { state.error!!.formattedMessage },
                        actions = listOf(
                            EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, loader::reload),
                            EmptyScreenAction(
                                MR.strings.action_open_in_web_view,
                                MaterialSymbols.Rounded.Public,
                                ::openInWebView,
                            ),
                        ),
                    )
                    !state.loaded -> LoadingScreen()
                    state.isEmpty -> EmptyScreen(
                        if (loader.isChapterComments) {
                            MR.strings.comments_empty_chapter
                        } else {
                            MR.strings.comments_empty_manga
                        },
                    )
                    else -> LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        itemsIndexed(state.rows, key = { _, row -> row.key }) { index, row ->
                            // The rule under a thread goes under the row that ends it.
                            val ruled = state.rows.getOrNull(index + 1) !is CommentRow.HideReplies
                            CommentThreadRow(
                                ancestors = row.ancestors,
                                onCollapse = { id -> CommentTree.find(state.roots, id)?.let(::toggleReplies) },
                            ) {
                                when (row) {
                                    is CommentRow.Body -> CommentItem(
                                        comment = row.comment,
                                        depth = row.ancestors.size,
                                        collapsed = row.collapsed,
                                        hiddenCount = row.hiddenCount,
                                        ruled = ruled,
                                        showChapter = !loader.isChapterComments,
                                        sourceName = loader.sourceName(row.comment),
                                        showAvatar = showAvatars,
                                        hideSpoilers = hideSpoilers,
                                        repliesExpanded = row.comment.id in state.expandedReplies,
                                        loadingReplies = row.comment.id in state.loadingReplies,
                                        referer = loader.siteOf(row.comment)?.let(::origin),
                                        onToggleCollapsed = { loader.toggleCollapsed(row.comment.id) },
                                        onToggleReplies = { toggleReplies(row.comment) },
                                        onOpenInBrowser = loader.url(row.comment)?.let { url ->
                                            { context.openInBrowser(url) }
                                        },
                                        onShrink = { scrollBackTo(row.comment.id) },
                                    )
                                    is CommentRow.MoreReplies -> ThreadAction(
                                        label = pluralStringResource(
                                            MR.plurals.comments_more_replies,
                                            row.count,
                                            row.count,
                                        ),
                                        loading = row.loading,
                                        onClick = { loader.loadReplies(row.comment) },
                                    )
                                    is CommentRow.HideReplies -> CommentRepliesRow(
                                        depth = row.ancestors.size,
                                        label = stringResource(MR.strings.comments_hide_replies),
                                        open = true,
                                        loading = row.loading,
                                        ruled = ruled,
                                        onClick = { toggleReplies(row.comment) },
                                    )
                                    is CommentRow.ContinueThread -> ThreadAction(
                                        label = pluralStringResource(
                                            MR.plurals.comments_continue_thread,
                                            row.count,
                                            row.count,
                                        ),
                                        loading = false,
                                        onClick = { loader.focus(row.comment.id) },
                                    )
                                }
                            }
                        }
                        // Only where fetching stopped short; while it runs, the next page is already coming.
                        if (state.loadingMore || state.hasMore) {
                            item(key = "more") {
                                ThreadAction(
                                    label = stringResource(MR.strings.comments_load_more),
                                    loading = state.loadingMore,
                                    onClick = loader::loadMore,
                                )
                            }
                        }
                    }
                }
            }

            // With comments on screen a failure is a banner, since what loaded is still worth reading.
            val error = state.error
            if (error != null && state.rows.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MaterialTheme.padding.medium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = with(context) { error.formattedMessage },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = loader::dismissError) { Text(stringResource(MR.strings.action_close)) }
                }
            }
        }
    }
}

@Composable
private fun CommentsHeader(
    state: CommentsState,
    onRefresh: () -> Unit,
    onSetKind: (CommentKind) -> Unit,
    onSetOriginFilter: (Long, TriState) -> Unit,
    onClearOriginFilter: () -> Unit,
    onSetSort: (CommentSort) -> Unit,
    onCollapseAll: () -> Unit,
    onExpandAll: () -> Unit,
    onClearFocus: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Starts are set so the title, the first icon and the chip all line up on the sheet's margin.
    Column(
        modifier = Modifier.padding(
            start = MaterialTheme.padding.extraSmall,
            end = MaterialTheme.padding.extraSmall,
            top = MaterialTheme.padding.extraSmall,
        ),
    ) {
        // Two rows of full-size targets would take a fifth of a phone's sheet.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides HEADER_TARGET) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (state.loaded) {
                        countLines(state).joinToString(" · ")
                    } else {
                        stringResource(MR.strings.comments)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                )
                IconButton(onClick = onDismiss) {
                    Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_close))
                }
            }
            // What is shown on the left, what to do with it on the right.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (CommentKind.REVIEWS in state.kinds && CommentKind.COMMENTS in state.kinds) {
                    KindToggle(
                        kind = state.kind,
                        modifier = Modifier.padding(start = 12.dp, end = MaterialTheme.padding.extraSmall),
                    ) { onSetKind(state.kind.next) }
                }
                if (state.origins.size > 1) {
                    SourceButton(state, onSetOriginFilter, onClearOriginFilter)
                }
                SortButton(state.sort, onSetSort)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onRefresh, enabled = !state.loading) {
                    Icon(MaterialSymbols.Rounded.Refresh, stringResource(MR.strings.action_webview_refresh))
                }
                if (state.collapsed.isEmpty()) {
                    IconButton(onClick = onCollapseAll, enabled = state.roots.isNotEmpty()) {
                        Icon(MaterialSymbols.Rounded.UnfoldLess, stringResource(MR.strings.comments_collapse_all))
                    }
                } else {
                    IconButton(onClick = onExpandAll) {
                        Icon(MaterialSymbols.Rounded.UnfoldMore, stringResource(MR.strings.comments_expand_all))
                    }
                }
            }
        }
        if (state.focus != null) {
            TextButton(
                onClick = onClearFocus,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.padding(start = 12.dp),
            ) {
                Icon(MaterialSymbols.Rounded.KeyboardArrowUp, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(MaterialTheme.padding.extraSmall))
                Text(stringResource(MR.strings.comments_back_to_thread))
            }
        }
    }
}

/** Reviews and comments counted apart while both are shown. A site with no total counts what arrived. */
@Composable
internal fun countLines(state: CommentsState): List<String> {
    val format = NumberFormat.getIntegerInstance()
    val both = CommentKind.REVIEWS in state.kinds && CommentKind.COMMENTS in state.kinds
    val reviews = state.reviewCount
    val comments = state.commentCount.takeIf { it > 0 || reviews > 0 } ?: state.roots.size
    val reviewText = pluralStringResource(MR.plurals.comments_reviews_count, reviews, format.format(reviews))
    val commentText = pluralStringResource(MR.plurals.comments_count, comments, format.format(comments))
    return when {
        both && state.kind == CommentKind.ALL -> listOf(reviewText, commentText)
        state.kind == CommentKind.REVIEWS || state.kinds == setOf(CommentKind.REVIEWS) -> listOf(reviewText)
        else -> listOf(commentText)
    }
}

/** Shows some sources alone or hides others, as the library's filters do. */
@Composable
private fun SourceButton(
    state: CommentsState,
    onSetOriginFilter: (Long, TriState) -> Unit,
    onClearOriginFilter: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = MaterialSymbols.Rounded.FilterList,
                contentDescription = stringResource(MR.strings.action_filter),
                tint = if (state.originFilter.isNotEmpty()) {
                    MaterialTheme.colorScheme.primary
                } else {
                    LocalContentColor.current
                },
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.origins.forEach { origin ->
                TriStateItem(
                    label = origin.count
                        ?.let { stringResource(MR.strings.comments_source_count, origin.name, it) }
                        ?: origin.name,
                    state = state.originFilter[origin.id] ?: TriState.DISABLED,
                    onClick = { onSetOriginFilter(origin.id, it) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.action_reset)) },
                enabled = state.originFilter.isNotEmpty(),
                onClick = onClearOriginFilter,
            )
        }
    }
}

@Composable
private fun SortButton(sort: CommentSort, onSetSort: (CommentSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(MaterialSymbols.AutoMirroredRounded.Sort, stringResource(MR.strings.action_sort))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            CommentSort.entries.forEach {
                RadioMenuItem(
                    text = { Text(stringResource(it.titleRes)) },
                    isChecked = it == sort,
                    onClick = {
                        expanded = false
                        onSetSort(it)
                    },
                )
            }
        }
    }
}

/** Cycles between everything, reviews only and comments only. */
@Composable
private fun KindToggle(kind: CommentKind, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val label = stringResource(
        when (kind) {
            CommentKind.ALL -> MR.strings.comments_kind_all
            CommentKind.REVIEWS -> MR.strings.comments_kind_reviews
            CommentKind.COMMENTS -> MR.strings.comments_kind_comments
        },
    )
    val selected = kind != CommentKind.ALL
    val tint = if (kind == CommentKind.COMMENTS) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = label },
        label = {
            Icon(
                imageVector = if (selected) MaterialSymbols.RoundedFilled.Star else MaterialSymbols.Rounded.Star,
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = tint.copy(alpha = 0.22f),
            selectedLabelColor = tint,
        ),
    )
}

@Composable
private fun ThreadAction(label: String, loading: Boolean, onClick: () -> Unit) {
    if (loading) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MaterialTheme.padding.small),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }
    } else {
        TextButton(onClick = onClick) { Text(label) }
    }
}

internal fun origin(url: String): String? = url.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/" }

private val HEADER_TARGET = 40.dp
