package mihon.desktop.ui.manga

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.RadioButtonUnchecked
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mihon.desktop.ui.components.SearchPill
import tachiyomi.domain.chapter.model.Chapter

val CHAPTER_CELL_MIN_WIDTH = 150.dp
val CHAPTER_CELL_SPACING = 8.dp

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
            TextButton(onClick = { isSortMenuOpen = true }) {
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
        FilledTonalIconToggleButton(checked = !grid, onCheckedChange = { onGridChange(false) }) {
            Icon(Icons.AutoMirrored.Filled.ViewList, contentDescription = "Ver em lista")
        }
        FilledTonalIconToggleButton(checked = grid, onCheckedChange = { onGridChange(true) }) {
            Icon(Icons.Default.GridView, contentDescription = "Ver em grade")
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
