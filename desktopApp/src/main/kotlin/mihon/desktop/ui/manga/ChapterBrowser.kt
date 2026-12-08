package mihon.desktop.ui.manga

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mihon.desktop.ui.components.SearchPill
import tachiyomi.domain.chapter.model.Chapter

val CHAPTER_CELL_MIN_WIDTH = 150.dp
val CHAPTER_CELL_SPACING = 8.dp

data class ChapterJumpVisibility(
    val showJumpToStart: Boolean,
    val showJumpToEnd: Boolean,
)

internal fun chapterJumpVisibility(
    hasChapters: Boolean,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    firstChapterItemIndex: Int,
    canScrollForward: Boolean,
): ChapterJumpVisibility {
    if (!hasChapters) {
        return ChapterJumpVisibility(showJumpToStart = false, showJumpToEnd = false)
    }
    val pastStart = firstVisibleItemIndex > firstChapterItemIndex ||
        (firstVisibleItemIndex == firstChapterItemIndex && firstVisibleItemScrollOffset > 0)
    return ChapterJumpVisibility(
        showJumpToStart = pastStart,
        showJumpToEnd = canScrollForward,
    )
}

private const val FAST_SCROLL_MAX_ANIMATED_ITEMS = 4
private const val FAST_SCROLL_DURATION_MILLIS = 250
private const val FAST_SCROLL_UP_GLIDE_PX = -220f
private const val FAST_SCROLL_DOWN_GLIDE_PX = 600f

internal fun resolveCurrentScrollIndex(
    visibleIndices: List<Int>,
    stickyHeaderIndex: Int,
    fallbackIndex: Int,
): Int {
    return visibleIndices.firstOrNull { it != stickyHeaderIndex } ?: fallbackIndex
}

internal fun computeFastScrollSnapIndex(
    currentIndex: Int,
    targetIndex: Int,
    maxAnimatedItems: Int = FAST_SCROLL_MAX_ANIMATED_ITEMS,
): Int? {
    val distance = targetIndex - currentIndex
    return when {
        distance > maxAnimatedItems -> targetIndex - maxAnimatedItems
        distance < -maxAnimatedItems -> targetIndex + maxAnimatedItems
        else -> null
    }
}

/**
 * Jumps close to [targetIndex] and performs a bounded 250ms glide without using
 * LazyListState.animateScrollToItem (which can crawl slowly when targeting a pinned stickyHeader).
 */
suspend fun LazyListState.fastScrollToItem(
    targetIndex: Int,
    stickyHeaderIndex: Int = -1,
) {
    val safeTarget = targetIndex.coerceAtLeast(0)
    val currentIndex = resolveCurrentScrollIndex(
        visibleIndices = layoutInfo.visibleItemsInfo.map { it.index },
        stickyHeaderIndex = stickyHeaderIndex,
        fallbackIndex = firstVisibleItemIndex,
    )
    val snapIndex = computeFastScrollSnapIndex(currentIndex, safeTarget)
    if (snapIndex != null) {
        scrollToItem(snapIndex.coerceAtLeast(0))
    }

    val scrollingDown = safeTarget > currentIndex
    val glidePx = if (scrollingDown) FAST_SCROLL_DOWN_GLIDE_PX else FAST_SCROLL_UP_GLIDE_PX
    animateScrollBy(
        value = glidePx,
        animationSpec = tween(
            durationMillis = FAST_SCROLL_DURATION_MILLIS,
            easing = FastOutSlowInEasing,
        ),
    )

    if (!scrollingDown || canScrollForward) {
        scrollToItem(safeTarget)
    }
}

@Composable
fun ChapterToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    sort: ChapterSort,
    onSortChange: (ChapterSort) -> Unit,
    grid: Boolean,
    onGridChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isSortMenuOpen by remember { mutableStateOf(false) }

    // Disable focus on stickyHeader toolbar buttons so clicking them (or closing DropdownMenu)
    // never triggers LazyColumn BringIntoView scrolling back toward the stickyHeader's logical index.
    val noFocus = Modifier.focusProperties { canFocus = false }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchPill(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = "Buscar capítulo por número ou nome",
            modifier = Modifier.weight(1f),
        )
        Box {
            TextButton(
                onClick = { isSortMenuOpen = true },
                modifier = noFocus,
            ) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(sort.label)
            }
            DropdownMenu(expanded = isSortMenuOpen, onDismissRequest = { isSortMenuOpen = false }) {
                ChapterSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        trailingIcon = {
                            if (option == sort) Icon(Icons.Default.Check, contentDescription = "Selecionado")
                        },
                        onClick = {
                            onSortChange(option)
                            isSortMenuOpen = false
                        },
                    )
                }
            }
        }
        FilledTonalIconToggleButton(
            checked = !grid,
            onCheckedChange = { onGridChange(false) },
            modifier = noFocus,
        ) {
            Icon(Icons.AutoMirrored.Filled.ViewList, contentDescription = "Ver em lista")
        }
        FilledTonalIconToggleButton(
            checked = grid,
            onCheckedChange = { onGridChange(true) },
            modifier = noFocus,
        ) {
            Icon(Icons.Default.GridView, contentDescription = "Ver em grade")
        }
    }
}

@Composable
fun ChapterJumpControls(
    canJumpToStart: Boolean,
    onJumpToStart: () -> Unit,
    canJumpToEnd: Boolean,
    onJumpToEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ChapterJumpIconButton(
            icon = Icons.Default.VerticalAlignTop,
            contentDescription = "Ir para o início",
            enabled = canJumpToStart,
            onClick = onJumpToStart,
        )
        ChapterJumpIconButton(
            icon = Icons.Default.VerticalAlignBottom,
            contentDescription = "Ir para o fim",
            enabled = canJumpToEnd,
            onClick = onJumpToEnd,
        )
    }
}

@Composable
private fun ChapterJumpIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.92f else 0.45f),
        contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
        shadowElevation = if (enabled) 4.dp else 0.dp,
        tonalElevation = if (enabled) 2.dp else 0.dp,
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun ChapterCell(
    chapter: Chapter,
    isLastReadTarget: Boolean,
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (isLastReadTarget) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
        },
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (chapter.read) 0.5f else 1f),
            ) {
                Text(
                    text = if (chapter.isRecognizedNumber) formatChapterNumber(chapter.chapterNumber) else chapter.name,
                    style = if (chapter.isRecognizedNumber) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = chapter.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onToggleRead) {
                Icon(
                    imageVector = if (chapter.read) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = if (chapter.read) "Marcar como não lido" else "Marcar como lido",
                    tint = if (chapter.read) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatChapterNumber(number: Double): String {
    return number.toBigDecimal().stripTrailingZeros().toPlainString()
}
