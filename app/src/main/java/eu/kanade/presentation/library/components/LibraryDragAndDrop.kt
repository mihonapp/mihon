package eu.kanade.presentation.library.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.library.LibraryItem
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState
import sh.calvin.reorderable.ReorderableLazyListState
import tachiyomi.domain.library.model.LibraryManga

/**
 * Drag state of one library page. Dragging selected items moves them as a group.
 */
@Stable
internal class LibraryDragState(
    private val haptic: HapticFeedback,
    initialItems: List<LibraryItem>,
) {

    /** The order on screen, which a drag rearranges before it's saved. */
    val localItems = initialItems.toMutableStateList()

    var isDragging by mutableStateOf(false)
        private set

    var groupSize by mutableIntStateOf(0)
        private set

    var items: List<LibraryItem> = emptyList()
    var selection: Set<Long> = emptySet()
    var onLongClick: (LibraryManga) -> Unit = {}
    var onReorder: (List<Long>) -> Unit = {}

    private var group: List<LibraryItem> = emptyList()
    private var hasMoved = false

    fun onDragStarted(id: Long) {
        group = if (id in selection) localItems.filter { it.id in selection } else emptyList()
        if (group.size > 1) {
            localItems.removeAll { it.id in selection && it.id != id }
        }
        groupSize = group.size
        hasMoved = false
        isDragging = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun move(fromKey: Any?, toKey: Any?) {
        val from = localItems.indexOfFirst { it.id == fromKey }
        val to = localItems.indexOfFirst { it.id == toKey }
        if (from == -1 || to == -1) return
        localItems.add(to, localItems.removeAt(from))
        hasMoved = true
    }

    fun onDragStopped(id: Long) {
        if (hasMoved) {
            if (group.size > 1) {
                val index = localItems.indexOfFirst { it.id == id }
                localItems.removeAt(index)
                localItems.addAll(index, group)
            }
            onReorder(localItems.map { it.id })
        } else {
            // Also catches up with library changes that arrived during the drag
            replaceLocalItems(items)
            if (id !in selection) {
                items.firstOrNull { it.id == id }?.let { onLongClick(it.libraryManga) }
            }
        }
        group = emptyList()
        groupSize = 0
        hasMoved = false
        isDragging = false
    }

    fun onItemsChanged(newItems: List<LibraryItem>) {
        if (!isDragging) replaceLocalItems(newItems)
    }

    private fun replaceLocalItems(newItems: List<LibraryItem>) {
        localItems.clear()
        localItems.addAll(newItems)
    }
}

@Composable
internal fun rememberLibraryDragState(
    items: List<LibraryItem>,
    selection: Set<Long>,
    onLongClick: (LibraryManga) -> Unit,
    onReorder: (List<Long>) -> Unit,
    onDragStateChanged: (Boolean) -> Unit,
): LibraryDragState {
    val haptic = LocalHapticFeedback.current
    val state = remember { LibraryDragState(haptic, items) }
    SideEffect {
        state.items = items
        state.selection = selection
        state.onLongClick = onLongClick
        state.onReorder = onReorder
    }
    LaunchedEffect(items) { state.onItemsChanged(items) }
    LaunchedEffect(state.isDragging) { onDragStateChanged(state.isDragging) }
    return state
}

internal typealias LibraryItemContent = @Composable (
    item: LibraryItem,
    dragModifier: Modifier,
    onLongClick: (() -> Unit)?,
    isDragging: Boolean,
) -> Unit

internal fun LazyGridScope.libraryItems(
    items: List<LibraryItem>,
    canDrag: Boolean,
    dragState: LibraryDragState,
    reorderableState: ReorderableLazyGridState,
    contentType: String,
    itemContent: LibraryItemContent,
) {
    if (!canDrag) {
        items(items = items, contentType = { contentType }) {
            itemContent(it, Modifier, { dragState.onLongClick(it.libraryManga) }, false)
        }
        return
    }
    items(
        items = dragState.localItems,
        key = { it.id },
        contentType = { contentType },
    ) { item ->
        ReorderableItem(reorderableState, key = item.id) { isDragging ->
            DraggableLibraryItem(item, isDragging, dragState, itemContent)
        }
    }
}

internal fun LazyListScope.libraryItems(
    items: List<LibraryItem>,
    canDrag: Boolean,
    dragState: LibraryDragState,
    reorderableState: ReorderableLazyListState,
    contentType: String,
    itemContent: LibraryItemContent,
) {
    if (!canDrag) {
        items(items = items, contentType = { contentType }) {
            itemContent(it, Modifier, { dragState.onLongClick(it.libraryManga) }, false)
        }
        return
    }
    items(
        items = dragState.localItems,
        key = { it.id },
        contentType = { contentType },
    ) { item ->
        ReorderableItem(reorderableState, key = item.id) { isDragging ->
            DraggableLibraryItem(item, isDragging, dragState, itemContent)
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.DraggableLibraryItem(
    item: LibraryItem,
    isDragging: Boolean,
    dragState: LibraryDragState,
    itemContent: LibraryItemContent,
) {
    Box {
        itemContent(
            item,
            Modifier.longPressDraggableHandle(
                onDragStarted = { dragState.onDragStarted(item.id) },
                onDragStopped = { dragState.onDragStopped(item.id) },
            ),
            // The drag handle selects on a long-press that doesn't move
            null,
            isDragging,
        )
        if (isDragging && dragState.groupSize > 1) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
            ) {
                Text(
                    text = dragState.groupSize.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}
