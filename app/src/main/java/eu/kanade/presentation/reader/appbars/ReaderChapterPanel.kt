package eu.kanade.presentation.reader.appbars

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapterListFilter
import eu.kanade.tachiyomi.ui.reader.model.applyChapterListFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.FilterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

private val panelPillHeight = 16.dp
private val panelHeaderHeight = 48.dp
private val panelEmptyHeight = 64.dp
private val panelAnimationMillis = 220
private val dragVelocityThreshold = 300.dp
private val panelReleaseDebounceMillis = 80L

internal val readerBottomBarVerticalPadding = 12.dp

@Composable
fun ReaderChapterPanel(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    chapters: List<Chapter>,
    currentChapterId: Long?,
    loadingChapterId: Long?,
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
    var isDragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val navigationBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The bar only shows while the sheet is closed.
    val barHeight = 48.dp + readerBottomBarVerticalPadding * 2
    val collapsedHeight = panelPillHeight + barHeight + navigationBarHeight
    // Keep most of the page visible while browsing chapters, like the reference sheet.
    val maxPanelHeight = screenHeight * 0.55f
    val listMaxHeight = (maxPanelHeight - panelPillHeight - panelHeaderHeight - navigationBarHeight)
        .coerceAtLeast(120.dp)
    val listHeight = (chapterRowHeight * visibleChapters.size.toFloat()).coerceAtMost(listMaxHeight)
    val contentHeight = if (visibleChapters.isEmpty()) panelEmptyHeight else listHeight
    val expandedHeight = (panelPillHeight + panelHeaderHeight + contentHeight + navigationBarHeight)
        .coerceAtMost(maxPanelHeight)
    val collapsedPx = with(density) { collapsedHeight.toPx() }
    val expandedPx = with(density) { expandedHeight.toPx() }
    val velocityThresholdPx = with(density) { dragVelocityThreshold.toPx() }
    val currentExpanded by rememberUpdatedState(expanded)
    val panelHeight = remember {
        Animatable(if (expanded) expandedPx else collapsedPx)
    }
    val panelBackgroundColor by animateColorAsState(
        targetValue = if (expanded) backgroundColor.copy(alpha = 1f) else backgroundColor,
        animationSpec = tween(panelAnimationMillis),
        label = "chapterPanelBackground",
    )

    LaunchedEffect(expanded, expandedPx) {
        if (!isDragging) {
            panelHeight.animateTo(
                targetValue = if (expanded) expandedPx else collapsedPx,
                animationSpec = tween(panelAnimationMillis, easing = FastOutSlowInEasing),
            )
        }
    }

    LaunchedEffect(expanded, currentChapterId) {
        if (!expanded) return@LaunchedEffect
        val currentIndex = visibleChapters.indexOfFirst { it.id == currentChapterId }
        if (currentIndex >= 0) {
            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    fun snapToNearest(velocity: Float) {
        val distance = expandedPx - collapsedPx
        val target = when {
            velocity < -velocityThresholdPx -> expandedPx
            velocity > velocityThresholdPx -> collapsedPx
            currentExpanded -> {
                if (panelHeight.value > collapsedPx + distance * 0.5f) expandedPx else collapsedPx
            }
            else -> {
                if (panelHeight.value > collapsedPx + distance * 0.25f) expandedPx else collapsedPx
            }
        }
        onExpandedChange(target == expandedPx)
        scope.launch {
            panelHeight.animateTo(
                targetValue = target,
                animationSpec = tween(panelAnimationMillis, easing = FastOutSlowInEasing),
            )
        }
    }

    val panelDragModifier = Modifier.pointerInput(collapsedPx, expandedPx) {
        val velocityTracker = VelocityTracker()
        detectVerticalDragGestures(
            onDragStart = {
                isDragging = true
                velocityTracker.resetTracking()
                scope.launch { panelHeight.stop() }
            },
            onDragEnd = {
                isDragging = false
                snapToNearest(velocityTracker.calculateVelocity().y)
            },
            onDragCancel = {
                isDragging = false
                snapToNearest(0f)
            },
            onVerticalDrag = { change, dragAmount ->
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                change.consume()
                scope.launch {
                    panelHeight.snapTo((panelHeight.value - dragAmount).coerceIn(collapsedPx, expandedPx))
                }
            },
        )
    }

    val listScrollConnection = remember(collapsedPx, expandedPx) {
        var releaseSnapJob: Job? = null
        var flingHandled = false
        fun movePanel(delta: Float) {
            isDragging = true
            releaseSnapJob?.cancel()
            val target = (panelHeight.value - delta).coerceIn(collapsedPx, expandedPx)
            scope.launch {
                panelHeight.snapTo(target)
                // Keep the expanded flag in sync when a drag takes the sheet to a boundary.
                if (target <= collapsedPx + 1f && currentExpanded) {
                    onExpandedChange(false)
                } else if (target >= expandedPx - 1f && !currentExpanded) {
                    onExpandedChange(true)
                }
            }
        }
        fun scheduleReleaseSnap() {
            releaseSnapJob?.cancel()
            releaseSnapJob = scope.launch {
                delay(panelReleaseDebounceMillis)
                isDragging = false
                snapToNearest(0f)
            }
        }
        object : NestedScrollConnection {
            // Down-drag closes the sheet with the finger even when the list has scroll room above;
            // up-drag opens it fully before the list scrolls.
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (panelHeight.value <= collapsedPx + 1f) return Offset.Zero
                if (delta > 0f) {
                    val consume = delta.coerceAtMost(panelHeight.value - collapsedPx)
                    movePanel(consume)
                    scheduleReleaseSnap()
                    return Offset(0f, consume)
                }
                if (panelHeight.value >= expandedPx - 1f) return Offset.Zero
                val consume = (-delta).coerceAtMost(expandedPx - panelHeight.value)
                movePanel(-consume)
                return Offset(0f, -consume)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                flingHandled = false
                val velocity = available.y
                if (panelHeight.value <= collapsedPx + 1f) return Velocity.Zero
                val closeSheet = velocity > velocityThresholdPx
                val openSheet = velocity < -velocityThresholdPx && panelHeight.value < expandedPx - 1f
                if (!closeSheet && !openSheet) return Velocity.Zero
                flingHandled = true
                releaseSnapJob?.cancel()
                isDragging = false
                snapToNearest(velocity)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (flingHandled) {
                    flingHandled = false
                    return Velocity.Zero
                }
                if (panelHeight.value > collapsedPx + 1f && panelHeight.value < expandedPx - 1f) {
                    releaseSnapJob?.cancel()
                    isDragging = false
                    snapToNearest(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(with(density) { panelHeight.value.toDp() })
            .clipToBounds()
            .nestedScroll(listScrollConnection)
            .background(panelBackgroundColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(panelDragModifier)
                .clickable { onExpandedChange(!expanded) }
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 4.dp)
                    .background(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(2.dp),
                    ),
            )
        }

        AnimatedVisibility(
            visible = !expanded,
            enter = fadeIn(tween(panelAnimationMillis)) + expandVertically(tween(panelAnimationMillis)),
            exit = fadeOut(tween(panelAnimationMillis)) + shrinkVertically(tween(panelAnimationMillis)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(panelDragModifier),
            ) {
                bar()
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(panelHeaderHeight)
                    .then(panelDragModifier)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(MR.strings.chapters),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (filter.isActive) {
                            stringResource(
                                MR.strings.chapter_count_filtered,
                                visibleChapters.size,
                                chapters.size,
                            )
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
                        .height(panelEmptyHeight),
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
                    modifier = Modifier.weight(1f),
                ) {
                    items(visibleChapters, key = { chapter -> chapter.id }) { chapter ->
                        ReaderChapterListItem(
                            chapter = chapter,
                            isCurrent = chapter.id == currentChapterId,
                            isLoading = chapter.id == loadingChapterId,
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
