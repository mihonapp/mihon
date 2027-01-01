package eu.kanade.presentation.reader.appbars

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.reader.components.AutoScrollControls
import eu.kanade.presentation.reader.components.ChapterNavigator
import eu.kanade.presentation.reader.components.ChapterNavigatorType
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapterListFilter
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import mihon.presentation.core.util.isTabletUi
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.presentation.core.components.material.padding

private val readerBarsSlideAnimationSpec = tween<IntOffset>(200)
private val readerBarsFadeAnimationSpec = tween<Float>(150)

@Composable
fun ReaderAppBars(
    visible: Boolean,

    mangaTitle: String?,
    chapterTitle: String?,
    navigateUp: () -> Unit,
    onClickTopAppBar: () -> Unit,
    bookmarked: Boolean,
    onToggleBookmarked: () -> Unit,
    onOpenInWebView: (() -> Unit)?,
    onOpenInBrowser: (() -> Unit)?,
    onShare: (() -> Unit)?,

    chapterNavigatorType: ChapterNavigatorType,
    verticalNavigatorHeight: Float,
    onNextChapter: () -> Unit,
    enabledNext: Boolean,
    onPreviousChapter: () -> Unit,
    enabledPrevious: Boolean,
    currentPage: Int,
    totalPages: Int,
    onPageIndexChange: (Int) -> Unit,
    onPageIndexChangeFinished: () -> Unit,

    showAutoScrollControls: Boolean,
    onAutoScrollFaster: () -> Unit,
    onStartAutoScroll: () -> Unit,
    onAutoScrollSlower: () -> Unit,

    readingMode: ReadingMode,
    onClickReadingMode: () -> Unit,
    orientation: ReaderOrientation,
    onClickOrientation: () -> Unit,
    cropEnabled: Boolean,
    onClickCropBorder: () -> Unit,
    onClickSettings: () -> Unit,

    chapters: List<Chapter>,
    currentChapterId: Long?,
    chapterListFilter: ReaderChapterListFilter,
    onChapterListFilterChange: (ReaderChapterListFilter) -> Unit,
    downloadedChapterIds: Set<Long>,
    loadingChapterId: Long?,
    chapterPanelExpanded: Boolean,
    onChapterPanelExpandedChange: (Boolean) -> Unit,
    onChapterClick: (Long) -> Unit,
    onChapterBookmarkClick: (Long) -> Unit,
    onPageTap: (Offset) -> Unit,
) {
    val backgroundColor = MaterialTheme.colorScheme
        .surfaceColorAtElevation(3.dp)
        .copy(alpha = if (isSystemInDarkTheme()) 0.9f else 0.95f)
    val sheetExpanded = rememberUpdatedState(chapterPanelExpanded)

    // The middle of the overlay sits over the reader page. While the menu is visible, vertical
    // drags there open or close the chapter sheet, since that's where users naturally start them.
    // The gesture direction is fixed once, so the hand's natural recoil at the end of a swipe
    // doesn't immediately reverse the action. Taps are forwarded to the viewer so its tap zones
    // keep working.
    val pageDragModifier = if (visible) {
        Modifier
            .pointerInput(Unit) {
                var direction = 0
                var handled = false
                detectVerticalDragGestures(
                    onDragStart = {
                        direction = 0
                        handled = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (direction == 0) direction = if (dragAmount < 0f) -1 else 1
                        if (handled) return@detectVerticalDragGestures
                        if (direction < 0 && !sheetExpanded.value) {
                            handled = true
                            change.consume()
                            onChapterPanelExpandedChange(true)
                        } else if (direction > 0 && sheetExpanded.value) {
                            handled = true
                            change.consume()
                            onChapterPanelExpandedChange(false)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val size = size
                    if (size.width > 0 && size.height > 0) {
                        onPageTap(Offset(offset.x / size.width, offset.y / size.height))
                    }
                }
            }
    } else {
        Modifier
    }
    val navigatorInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)

    Column(modifier = Modifier.fillMaxHeight()) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(readerBarsSlideAnimationSpec) { -it } + fadeIn(readerBarsFadeAnimationSpec),
            exit = slideOutVertically(readerBarsSlideAnimationSpec) { -it } + fadeOut(readerBarsFadeAnimationSpec),
        ) {
            ReaderTopBar(
                modifier = Modifier
                    .background(backgroundColor)
                    .clickable(onClick = onClickTopAppBar),
                mangaTitle = mangaTitle,
                chapterTitle = chapterTitle,
                navigateUp = navigateUp,
                bookmarked = bookmarked,
                onToggleBookmarked = onToggleBookmarked,
                onOpenInWebView = onOpenInWebView,
                onOpenInBrowser = onOpenInBrowser,
                onShare = onShare,
            )
        }

        if (!chapterNavigatorType.isHorizontal()) {
            val sliderOnLeft = chapterNavigatorType == ChapterNavigatorType.VERTICAL_LEFT
            CompositionLocalProvider(
                LocalLayoutDirection provides if (sliderOnLeft) LayoutDirection.Ltr else LayoutDirection.Rtl,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(navigatorInsets.only(WindowInsetsSides.Horizontal))
                        .then(pageDragModifier),
                ) {
                    AnimatedVisibility(
                        visible = visible,
                        enter = slideInHorizontally(readerBarsSlideAnimationSpec) { if (sliderOnLeft) -it else it } +
                            fadeIn(readerBarsFadeAnimationSpec),
                        exit = slideOutHorizontally(readerBarsSlideAnimationSpec) { if (sliderOnLeft) -it else it } +
                            fadeOut(readerBarsFadeAnimationSpec),
                    ) {
                        Row {
                            Spacer(modifier = Modifier.width(MaterialTheme.padding.small))
                            Box(
                                modifier = Modifier.fillMaxHeight(),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                ChapterNavigator(
                                    modifier = Modifier.fillMaxHeight(verticalNavigatorHeight),
                                    type = chapterNavigatorType,
                                    onNextChapter = onNextChapter,
                                    enabledNext = enabledNext,
                                    onPreviousChapter = onPreviousChapter,
                                    enabledPrevious = enabledPrevious,
                                    currentPage = currentPage,
                                    totalPages = totalPages,
                                    onPageIndexChange = onPageIndexChange,
                                    onPageIndexChangeFinished = onPageIndexChangeFinished,
                                )
                            }
                        }
                    }
                    // Across from the navigator rather than in the bottom bar, which would lift its bottom off the bar
                    AnimatedVisibility(
                        visible = visible && showAutoScrollControls,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        enter = slideInVertically(readerBarsSlideAnimationSpec) { it } +
                            fadeIn(readerBarsFadeAnimationSpec),
                        exit = slideOutVertically(readerBarsSlideAnimationSpec) { it } +
                            fadeOut(readerBarsFadeAnimationSpec),
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            AutoScrollControls(
                                onFaster = onAutoScrollFaster,
                                onStart = onStartAutoScroll,
                                onSlower = onAutoScrollSlower,
                                modifier = Modifier.padding(bottom = if (isTabletUi()) 24.dp else 8.dp),
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f).then(pageDragModifier))
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(readerBarsSlideAnimationSpec) { it } + fadeIn(readerBarsFadeAnimationSpec),
            exit = slideOutVertically(readerBarsSlideAnimationSpec) { it } + fadeOut(readerBarsFadeAnimationSpec),
        ) {
            Column {
                AnimatedVisibility(
                    visible = chapterNavigatorType.isHorizontal() && !chapterPanelExpanded,
                    enter = fadeIn(readerBarsFadeAnimationSpec) + expandVertically(tween(200)),
                    exit = fadeOut(readerBarsFadeAnimationSpec) + shrinkVertically(tween(200)),
                ) {
                    Column(
                        modifier = Modifier.pointerInput(Unit) {
                            // A vertical drag on the slider row also opens the chapter sheet.
                            detectVerticalDragGestures { change, dragAmount ->
                                if (dragAmount < 0f) {
                                    change.consume()
                                    onChapterPanelExpandedChange(true)
                                }
                            }
                        },
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                    ) {
                        if (showAutoScrollControls) {
                            AutoScrollControls(
                                onFaster = onAutoScrollFaster,
                                onStart = onStartAutoScroll,
                                onSlower = onAutoScrollSlower,
                                modifier = Modifier
                                    .align(AbsoluteAlignment.Right)
                                    .windowInsetsPadding(navigatorInsets.only(WindowInsetsSides.Right)),
                            )
                        }
                        ChapterNavigator(
                            modifier = Modifier.windowInsetsPadding(navigatorInsets.only(WindowInsetsSides.Horizontal)),
                            type = chapterNavigatorType,
                            onNextChapter = onNextChapter,
                            enabledNext = enabledNext,
                            onPreviousChapter = onPreviousChapter,
                            enabledPrevious = enabledPrevious,
                            currentPage = currentPage,
                            totalPages = totalPages,
                            onPageIndexChange = onPageIndexChange,
                            onPageIndexChangeFinished = onPageIndexChangeFinished,
                        )
                        Spacer(Modifier.height(MaterialTheme.padding.small))
                    }
                }
                ReaderChapterPanel(
                    expanded = chapterPanelExpanded,
                    onExpandedChange = onChapterPanelExpandedChange,
                    chapters = chapters,
                    currentChapterId = currentChapterId,
                    filter = chapterListFilter,
                    onFilterChange = onChapterListFilterChange,
                    downloadedChapterIds = downloadedChapterIds,
                    loadingChapterId = loadingChapterId,
                    onChapterClick = onChapterClick,
                    onBookmarkClick = onChapterBookmarkClick,
                    backgroundColor = backgroundColor,
                ) {
                    ReaderBottomBar(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = MaterialTheme.padding.small)
                            .padding(vertical = readerBottomBarVerticalPadding),
                        readingMode = readingMode,
                        onClickReadingMode = onClickReadingMode,
                        orientation = orientation,
                        onClickOrientation = onClickOrientation,
                        cropEnabled = cropEnabled,
                        onClickCropBorder = onClickCropBorder,
                        onClickSettings = onClickSettings,
                    )
                }
            }
        }
    }
}
