package eu.kanade.presentation.manga.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.data.download.model.Download
import me.saket.swipe.SwipeableActionsBox
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.BookmarkAdd
import mihon.icons.materialsymbols.rounded.BookmarkRemove
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.FileDownloadOff
import mihon.icons.materialsymbols.rounded.Lock
import mihon.icons.materialsymbols.rounded.LockOpenRight
import mihon.icons.materialsymbols.rounded.MusicNote
import mihon.icons.materialsymbols.rounded.RemoveDone
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.Translate
import mihon.icons.materialsymbols.rounded.Visibility
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import mihon.icons.materialsymbols.roundedfilled.Circle
import tachiyomi.domain.chapter.model.ChapterStats
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.DISABLED_ALPHA
import tachiyomi.presentation.core.components.material.IconButtonTokens
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.selectedBackground
import kotlin.time.Instant

@Composable
fun MangaChapterListItem(
    title: String,
    date: String?,
    readProgress: String?,
    scanlator: String?,
    language: String?,
    contentAccess: ContentAccess,
    now: Instant,
    hasMusic: Boolean,
    stats: ChapterStats?,
    thumbnail: Any?,
    thumbnailRatio: Float,
    read: Boolean,
    readable: Boolean,
    bookmark: Boolean,
    selected: Boolean,
    downloadIndicatorEnabled: Boolean,
    downloadStateProvider: () -> Download.State,
    downloadProgressProvider: () -> Int,
    chapterSwipeStartAction: LibraryPreferences.ChapterSwipeAction,
    chapterSwipeEndAction: LibraryPreferences.ChapterSwipeAction,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
    onDownloadClick: ((ChapterDownloadAction) -> Unit)?,
    onChapterSwipe: (LibraryPreferences.ChapterSwipeAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val start = getSwipeAction(
        action = chapterSwipeStartAction,
        read = read,
        readable = readable,
        bookmark = bookmark,
        downloadState = downloadStateProvider(),
        background = MaterialTheme.colorScheme.primaryContainer,
        onSwipe = { onChapterSwipe(chapterSwipeStartAction) },
    )
    val end = getSwipeAction(
        action = chapterSwipeEndAction,
        read = read,
        readable = readable,
        bookmark = bookmark,
        downloadState = downloadStateProvider(),
        background = MaterialTheme.colorScheme.primaryContainer,
        onSwipe = { onChapterSwipe(chapterSwipeEndAction) },
    )

    SwipeableActionsBox(
        modifier = Modifier.clipToBounds(),
        startActions = listOfNotNull(start),
        endActions = listOfNotNull(end),
        swipeThreshold = swipeActionThreshold,
        backgroundUntilSwipeThreshold = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Row(
            modifier = modifier
                .selectedBackground(selected)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .padding(
                    start = 16.dp,
                    top = if (thumbnail != null) 4.dp else 12.dp,
                    end = 8.dp,
                    bottom = if (thumbnail != null) 4.dp else 12.dp,
                ),
        ) {
            if (thumbnail != null) {
                AsyncImage(
                    model = thumbnail,
                    placeholder = ColorPainter(Color(0x1F888888)),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = 12.dp)
                        .height(60.dp)
                        .aspectRatio(thumbnailRatio)
                        .clip(MaterialTheme.shapes.extraSmall),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .align(Alignment.CenterVertically),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val emphasis = if (read) DISABLED_ALPHA else 1f
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    var textHeight by remember { mutableIntStateOf(0) }
                    val titleIconModifier = Modifier
                        .sizeIn(maxHeight = with(LocalDensity.current) { textHeight.toDp() - 2.dp })
                    val titleColor = LocalContentColor.current.copy(alpha = emphasis)
                    if (!read) {
                        Icon(
                            imageVector = MaterialSymbols.RoundedFilled.Circle,
                            contentDescription = stringResource(MR.strings.unread),
                            modifier = Modifier
                                .height(8.dp)
                                .padding(end = 4.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (bookmark) {
                        Icon(
                            imageVector = MaterialSymbols.RoundedFilled.Bookmark,
                            contentDescription = stringResource(MR.strings.action_filter_bookmarked),
                            modifier = titleIconModifier,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    ChapterAccessMark(
                        contentAccess = contentAccess,
                        now = now,
                        modifier = titleIconModifier,
                        tint = titleColor,
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { textHeight = it.size.height },
                        color = titleColor,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasMusic) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.MusicNote,
                            contentDescription = stringResource(MR.strings.chapter_has_music),
                            modifier = titleIconModifier,
                            tint = titleColor,
                        )
                    }
                }

                val subtitleStyle = MaterialTheme.typography.bodySmall
                    .merge(
                        color = LocalContentColor.current
                            .copy(alpha = if (read) DISABLED_ALPHA else SECONDARY_ALPHA),
                    )
                ProvideTextStyle(value = subtitleStyle) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (language != null) {
                            Pill(
                                text = language,
                                style = MaterialTheme.typography.labelSmall,
                                icon = MaterialSymbols.Rounded.Translate,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .alpha(emphasis),
                            )
                        }
                        val subtitleParts = listOfNotNull(
                            date?.let { SubtitlePart(it) },
                            readProgress?.let { progress ->
                                SubtitlePart(
                                    text = progress,
                                    color = LocalContentColor.current.copy(alpha = DISABLED_ALPHA),
                                )
                            },
                            scanlator?.let { SubtitlePart(it) },
                        )
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            subtitleParts.forEachIndexed { index, part ->
                                if (index > 0) {
                                    DotSeparatorText()
                                }
                                Text(
                                    text = part.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = part.color,
                                )
                            }
                        }
                        if (stats != null) {
                            ChapterStatCounts(stats = stats, tint = subtitleStyle.color)
                        }
                    }
                }
            }

            if (readable) {
                ChapterDownloadIndicator(
                    enabled = downloadIndicatorEnabled,
                    modifier = Modifier.padding(start = 4.dp),
                    downloadStateProvider = downloadStateProvider,
                    downloadProgressProvider = downloadProgressProvider,
                    onClick = { onDownloadClick?.invoke(it) },
                )
            } else {
                Spacer(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(IconButtonTokens.StateLayerSize),
                )
            }
        }
    }
}

@Composable
private fun ChapterStatCounts(stats: ChapterStats, tint: Color) {
    Row(
        modifier = Modifier.padding(start = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        stats.views?.let { views ->
            ChapterStatCount(
                icon = MaterialSymbols.Rounded.Visibility,
                label = stringResource(MR.strings.manga_about_views),
                count = views,
                tint = tint,
            )
        }
        stats.likes?.let { likes ->
            ChapterStatCount(
                icon = MaterialSymbols.Rounded.Favorite,
                label = stringResource(MR.strings.manga_about_likes),
                count = likes,
                tint = tint,
            )
        }
    }
}

@Composable
private fun ChapterStatCount(icon: ImageVector, label: String, count: Long, tint: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(14.dp),
            tint = tint,
        )
        Text(
            text = formatCompactCount(count),
            maxLines = 1,
        )
    }
}

private data class SubtitlePart(
    val text: String,
    val color: Color = Color.Unspecified,
)

/** The lock, unlocked or wait mark before a chapter's title. Shows nothing once a scheduled chapter is free. */
@Composable
fun ChapterAccessMark(
    contentAccess: ContentAccess,
    now: Instant,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    when (contentAccess) {
        ContentAccess.Open -> {}
        ContentAccess.Unlocked -> {
            Icon(
                imageVector = MaterialSymbols.Rounded.LockOpenRight,
                contentDescription = stringResource(MR.strings.chapter_unlocked),
                modifier = modifier,
                tint = tint,
            )
        }
        ContentAccess.Locked -> {
            Icon(
                imageVector = MaterialSymbols.Rounded.Lock,
                contentDescription = stringResource(MR.strings.chapter_locked),
                modifier = modifier,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        is ContentAccess.Scheduled -> {
            if (contentAccess.isLockedAt(now)) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Schedule,
                    contentDescription = null,
                    modifier = modifier,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = unlockWaitText(contentAccess.unlockAt, now),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 2.dp),
                )
            }
        }
    }
}

@Composable
internal fun unlockWaitText(unlockAt: Instant, now: Instant): String {
    val wait = unlockAt - now
    return when {
        wait.inWholeDays > 0 -> stringResource(MR.strings.chapter_unlock_wait_days, wait.inWholeDays)
        wait.inWholeHours > 0 -> stringResource(MR.strings.chapter_unlock_wait_hours, wait.inWholeHours)
        else -> stringResource(MR.strings.chapter_unlock_wait_minutes, wait.inWholeMinutes.coerceAtLeast(1))
    }
}

private fun getSwipeAction(
    action: LibraryPreferences.ChapterSwipeAction,
    read: Boolean,
    readable: Boolean,
    bookmark: Boolean,
    downloadState: Download.State,
    background: Color,
    onSwipe: () -> Unit,
): me.saket.swipe.SwipeAction? {
    return when (action) {
        LibraryPreferences.ChapterSwipeAction.ToggleRead -> swipeAction(
            icon = if (!read) MaterialSymbols.Rounded.Check else MaterialSymbols.Rounded.RemoveDone,
            background = background,
            isUndo = read,
            onSwipe = onSwipe,
        )
        LibraryPreferences.ChapterSwipeAction.ToggleBookmark -> swipeAction(
            icon = if (!bookmark) MaterialSymbols.Rounded.BookmarkAdd else MaterialSymbols.Rounded.BookmarkRemove,
            background = background,
            isUndo = bookmark,
            onSwipe = onSwipe,
        )
        LibraryPreferences.ChapterSwipeAction.Download -> if (readable) {
            swipeAction(
                icon = when (downloadState) {
                    Download.State.NOT_DOWNLOADED, Download.State.ERROR -> MaterialSymbols.Rounded.Download
                    Download.State.QUEUE, Download.State.DOWNLOADING -> MaterialSymbols.Rounded.FileDownloadOff
                    Download.State.DOWNLOADED -> MaterialSymbols.Rounded.Delete
                },
                background = background,
                onSwipe = onSwipe,
            )
        } else {
            null
        }
        LibraryPreferences.ChapterSwipeAction.Disabled -> null
    }
}

private fun swipeAction(
    onSwipe: () -> Unit,
    icon: ImageVector,
    background: Color,
    isUndo: Boolean = false,
): me.saket.swipe.SwipeAction {
    return me.saket.swipe.SwipeAction(
        icon = {
            Icon(
                modifier = Modifier.padding(16.dp),
                imageVector = icon,
                tint = contentColorFor(background),
                contentDescription = null,
            )
        },
        background = background,
        onSwipe = onSwipe,
        isUndo = isUndo,
    )
}

private val swipeActionThreshold = 56.dp
