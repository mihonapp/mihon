package eu.kanade.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.presentation.kybio.CoverImage
import eu.kanade.presentation.kybio.SearchPill
import eu.kanade.presentation.kybio.TintColors
import eu.kanade.presentation.kybio.glassPanel
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Sort
import mihon.icons.materialsymbols.automirroredroundedfilled.ViewList
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.RadioButtonUnchecked
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.roundedfilled.CheckCircle
import mihon.icons.materialsymbols.roundedfilled.Favorite
import mihon.icons.materialsymbols.roundedfilled.GridView
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.active

private val ScreenPadding = 20.dp

/** The desktop app's details header: the cover beside the title, author and status. */
@Composable
fun KybioMangaHeader(
    manga: Manga,
    appBarPadding: Dp,
    onCoverClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = appBarPadding + 4.dp, start = ScreenPadding, end = ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        CoverImage(
            coverModel = manga,
            contentDescription = manga.title,
            modifier = Modifier
                .width(132.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onCoverClick),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp, lineHeight = 36.sp),
            )
            val author = manga.author?.takeIf { it.isNotBlank() }
            if (author != null) {
                Text(
                    text = stringResource(MR.strings.manga_author_line, author),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            manga.artist?.takeIf { it.isNotBlank() && it != author }?.let { artist ->
                Text(
                    text = stringResource(MR.strings.manga_artist_line, artist),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = stringResource(MR.strings.manga_status_line, mangaStatusText(manga.status)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Add to the library in the cover's color, and fetch new chapters from the source. */
@Composable
fun KybioMangaActions(
    favorite: Boolean,
    isRefreshing: Boolean,
    colors: TintColors,
    onAddToLibraryClicked: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = ScreenPadding, top = 16.dp, end = ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = onAddToLibraryClicked,
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
        ) {
            val favoriteIcon = if (favorite) {
                MaterialSymbols.RoundedFilled.Favorite
            } else {
                MaterialSymbols.Rounded.Favorite
            }
            Icon(
                imageVector = favoriteIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(if (favorite) MR.strings.in_library else MR.strings.add_to_library),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FilledTonalButton(
            onClick = onRefresh,
            enabled = !isRefreshing,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
        ) {
            if (isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(MaterialSymbols.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(
                    if (isRefreshing) MR.strings.manga_refreshing else MR.strings.manga_refresh_from_source,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The synopsis, collapsed to a few lines until tapped, and the genres as chips. */
@Composable
fun KybioMangaDescription(
    description: String?,
    genres: List<String>?,
    defaultExpanded: Boolean,
    onTagSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(defaultExpanded) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = ScreenPadding, top = 16.dp, end = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!description.isNullOrBlank()) {
            Column(
                modifier = Modifier.clickable { expanded = !expanded },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(MR.strings.manga_synopsis),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = description.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val shownGenres = genres.orEmpty().filter { it.isNotBlank() }
        if (shownGenres.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                shownGenres.forEach { genre -> GenreChip(genre, onTagSearch) }
            }
        }
    }
}

private const val COLLAPSED_LINES = 4

/** Searching is the tap; copying the genre stays one step away, as in the classic details screen. */
@Composable
private fun GenreChip(genre: String, onTagSearch: (String) -> Unit) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { showMenu = true }, label = { Text(genre) })
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.action_search)) },
                onClick = {
                    showMenu = false
                    onTagSearch(genre)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.action_copy_to_clipboard)) },
                onClick = {
                    showMenu = false
                    context.copyToClipboard(genre, genre)
                },
            )
        }
    }
}

/**
 * The sticky glass panel above the chapters: how many there are, a button to continue, the chapter search,
 * sorting and filters, and the list or grid switch.
 */
@Composable
fun KybioChapterPanel(
    totalCount: Int,
    shownCount: Int,
    resumeChapter: Chapter?,
    colors: TintColors,
    query: String,
    onQueryChange: (String) -> Unit,
    hasFilters: Boolean,
    onFilterClicked: () -> Unit,
    showGrid: Boolean,
    onShowGridChange: (Boolean) -> Unit,
    onContinueReading: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .glassPanel()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (query.isBlank()) {
                    pluralStringResource(
                        MR.plurals.manga_num_chapters,
                        count = totalCount,
                        totalCount,
                    )
                } else {
                    stringResource(MR.strings.manga_chapters_shown, shownCount, totalCount)
                },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.weight(0.01f))
            if (resumeChapter != null) {
                Button(
                    onClick = onContinueReading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .height(40.dp),
                ) {
                    Icon(MaterialSymbols.RoundedFilled.PlayArrow, contentDescription = null, Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(MR.strings.manga_continue_chapter, resumeChapter.name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (totalCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchPill(
                    query = query,
                    onQueryChange = onQueryChange,
                    placeholder = stringResource(MR.strings.manga_search_chapter),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onFilterClicked) {
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRounded.Sort,
                        contentDescription = stringResource(MR.strings.action_sort),
                        tint = if (hasFilters) MaterialTheme.colorScheme.active else MaterialTheme.colorScheme.primary,
                    )
                }
                FilledTonalIconToggleButton(checked = !showGrid, onCheckedChange = { onShowGridChange(false) }) {
                    Icon(
                        imageVector = MaterialSymbols.AutoMirroredRoundedFilled.ViewList,
                        contentDescription = stringResource(MR.strings.manga_chapters_as_list),
                        modifier = Modifier.size(20.dp),
                    )
                }
                FilledTonalIconToggleButton(checked = showGrid, onCheckedChange = { onShowGridChange(true) }) {
                    Icon(
                        imageVector = MaterialSymbols.RoundedFilled.GridView,
                        contentDescription = stringResource(MR.strings.manga_chapters_as_grid),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** A chapter in the grid: its number large, its name small, and the read toggle. */
@Composable
fun KybioChapterCell(
    chapter: Chapter,
    isResumeTarget: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val container = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        isResumeTarget -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
    }
    Surface(
        color = container,
        shape = shape,
        modifier = modifier
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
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
                    text = if (chapter.isRecognizedNumber) formatCellNumber(chapter.chapterNumber) else chapter.name,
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
            ReadToggle(read = chapter.read, onToggleRead = onToggleRead, iconSize = 18.dp)
        }
    }
}

@Composable
fun ReadToggle(
    read: Boolean,
    onToggleRead: () -> Unit,
    iconSize: Dp = 24.dp,
) {
    IconButton(onClick = onToggleRead) {
        Icon(
            imageVector = if (read) {
                MaterialSymbols.RoundedFilled.CheckCircle
            } else {
                MaterialSymbols.Rounded.RadioButtonUnchecked
            },
            contentDescription = stringResource(
                if (read) MR.strings.action_mark_as_unread else MR.strings.action_mark_as_read,
            ),
            tint = if (read) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(iconSize),
        )
    }
}

private fun formatCellNumber(number: Double): String {
    return number.toBigDecimal().stripTrailingZeros().toPlainString()
}
