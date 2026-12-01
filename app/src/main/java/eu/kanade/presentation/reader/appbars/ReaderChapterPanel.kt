package eu.kanade.presentation.reader.appbars

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapterListFilter
import eu.kanade.tachiyomi.ui.reader.model.applyChapterListFilter
import kotlin.math.abs
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.FilterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

private val dragThreshold = 24.dp
private val velocityThreshold = 400.dp

@Composable
fun ReaderChapterPanel(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    chapters: List<Chapter>,
    currentChapterId: Long?,
    filter: ReaderChapterListFilter,
    onFilterChange: (ReaderChapterListFilter) -> Unit,
    downloadedChapterIds: Set<Long>,
    onChapterClick: (Long) -> Unit,
    onBookmarkClick: (Long) -> Unit,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    bar: @Composable () -> Unit,
) {
    val visibleChapters = remember(chapters, filter, downloadedChapterIds) {
        chapters.asReversed().applyChapterListFilter(filter) { chapter -> chapter.id in downloadedChapterIds }
    }
    val listState = rememberLazyListState()
    var filterMenuExpanded by remember { mutableStateOf(false) }
    var accumulatedDrag by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val listMaxHeight = (screenHeight * 0.72f - 72.dp).coerceAtLeast(120.dp)
    val listHeight = (chapterRowHeight * visibleChapters.size.toFloat()).coerceAtMost(listMaxHeight)
    val dragThresholdPx = with(density) { dragThreshold.toPx() }
    val velocityThresholdPx = with(density) { velocityThreshold.toPx() }

    LaunchedEffect(expanded, currentChapterId) {
        if (!expanded) return@LaunchedEffect
        val currentIndex = visibleChapters.indexOfFirst { it.id == currentChapterId }
        if (currentIndex >= 0) {
            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(backgroundColor),
    ) {
        Column(
            modifier = Modifier.draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta -> accumulatedDrag += delta },
                onDragStopped = { velocity ->
                    val shouldExpand = if (abs(accumulatedDrag) >= dragThresholdPx) {
                        accumulatedDrag < 0f
                    } else {
                        velocity < -velocityThresholdPx
                    }
                    onExpandedChange(shouldExpand)
                    accumulatedDrag = 0f
                },
            ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onExpandedChange(!expanded) }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 32.dp, height = 4.dp)
                        .background(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(2.dp),
                        ),
                )
            }
            if (!expanded) {
                bar()
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(MR.strings.chapters),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (filter.isActive) {
                                stringResource(MR.strings.chapter_count_filtered, visibleChapters.size, chapters.size)
                            } else {
                                pluralStringResource(MR.plurals.chapter_count, chapters.size, chapters.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box {
                        IconButton(onClick = { filterMenuExpanded = true }) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.FilterList,
                                contentDescription = stringResource(MR.strings.action_filter),
                            )
                        }
                        if (filter.isActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 10.dp, end = 10.dp)
                                    .size(6.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                            )
                        }
                        DropdownMenu(
                            expanded = filterMenuExpanded,
                            onDismissRequest = { filterMenuExpanded = false },
                        ) {
                            FilterMenuItem(
                                text = stringResource(MR.strings.action_filter_unread),
                                checked = filter.unreadOnly,
                                onClick = { onFilterChange(filter.copy(unreadOnly = !filter.unreadOnly)) },
                            )
                            FilterMenuItem(
                                text = stringResource(MR.strings.action_filter_bookmarked),
                                checked = filter.bookmarkedOnly,
                                onClick = { onFilterChange(filter.copy(bookmarkedOnly = !filter.bookmarkedOnly)) },
                            )
                            FilterMenuItem(
                                text = stringResource(MR.strings.label_downloaded),
                                checked = filter.downloadedOnly,
                                onClick = { onFilterChange(filter.copy(downloadedOnly = !filter.downloadedOnly)) },
                            )
                            if (filter.isActive) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(MR.strings.clear_filters)) },
                                    onClick = {
                                        onFilterChange(ReaderChapterListFilter())
                                        filterMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                if (visibleChapters.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(MR.strings.no_chapters_match_filters),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(listHeight),
                    ) {
                        items(visibleChapters, key = { chapter -> chapter.id }) { chapter ->
                            ReaderChapterListItem(
                                chapter = chapter,
                                isCurrent = chapter.id == currentChapterId,
                                isDownloaded = chapter.id in downloadedChapterIds,
                                onClick = { onChapterClick(chapter.id) },
                                onToggleBookmark = { onBookmarkClick(chapter.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterMenuItem(
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text) },
        onClick = onClick,
        leadingIcon = {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
            )
        },
    )
}
