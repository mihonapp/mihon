package mihon.desktop.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun desktopScrollbarStyle(
    unhoverColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
    hoverColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f),
): ScrollbarStyle {
    return ScrollbarStyle(
        minimalHeight = 36.dp,
        thickness = 8.dp,
        shape = RoundedCornerShape(4.dp),
        hoverDurationMillis = 300,
        unhoverColor = unhoverColor,
        hoverColor = hoverColor,
    )
}

@Composable
fun readerDarkScrollbarStyle(): ScrollbarStyle {
    return desktopScrollbarStyle(
        unhoverColor = Color.White.copy(alpha = 0.40f),
        hoverColor = Color.White.copy(alpha = 0.80f),
    )
}

@Composable
fun DesktopVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    style: ScrollbarStyle = desktopScrollbarStyle(),
) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState = listState),
        modifier = modifier,
        style = style,
    )
}

@Composable
fun DesktopVerticalScrollbar(
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    style: ScrollbarStyle = desktopScrollbarStyle(),
) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState = gridState),
        modifier = modifier,
        style = style,
    )
}

@Composable
fun DesktopVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    style: ScrollbarStyle = desktopScrollbarStyle(),
) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState = scrollState),
        modifier = modifier,
        style = style,
    )
}
