// Adapted from https://github.com/mihonapp/mihon/pull/3617
// Copyright NGB-Was-Taken, Apache-2.0
package mihon.feature.recents

import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.domain.ui.model.TimeFormat
import eu.kanade.presentation.components.relativeDateText
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.ChapterDownloadIndicator
import eu.kanade.presentation.manga.components.DotSeparatorText
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.updates.UpdatesUiModel
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.updates.UpdatesItem
import eu.kanade.tachiyomi.util.lang.toTimestampString
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import mihon.icons.materialsymbols.roundedfilled.Circle
import tachiyomi.domain.updates.model.UpdatesWithRelations
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.DISABLED_ALPHA
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.selectedBackground
import kotlin.time.Clock
import kotlin.time.Instant

// Matches HistoryItem's height so covers and spacing line up between tabs.
private val LargeItemHeight = 96.dp

@Composable
fun UpdatesUiItem(
    update: UpdatesWithRelations,
    selected: Boolean,
    readProgress: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickCover: (() -> Unit)?,
    onDownloadChapter: ((ChapterDownloadAction) -> Unit)?,
    // Download Indicator
    downloadStateProvider: () -> Download.State,
    downloadProgressProvider: () -> Int,
    showUpdateTime: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    ChapterRow(
        update = update,
        selected = selected,
        readProgress = readProgress,
        onClick = onClick,
        onLongClick = onLongClick,
        onClickCover = onClickCover,
        onDownloadChapter = onDownloadChapter,
        downloadStateProvider = downloadStateProvider,
        downloadProgressProvider = downloadProgressProvider,
        showCover = true,
        showMangaTitle = true,
        showUpdateTime = showUpdateTime,
        compact = compact,
        modifier = modifier,
    )
}

@Composable
fun GroupedUpdatesUiItem(
    modifier: Modifier = Modifier,
    updateModelItems: List<UpdatesUiModel.Item>,
    selectionMode: Boolean,
    onUpdateSelected: (UpdatesItem, Boolean, Boolean) -> Unit,
    onClickCover: (() -> Unit)?,
    onClickUpdate: (UpdatesItem) -> Unit,
    onDownloadChapter: (List<UpdatesItem>, ChapterDownloadAction) -> Unit,
    collapseGrouped: Boolean,
    showUpdateTime: Boolean,
    compact: Boolean,
) {
    val haptic = LocalHapticFeedback.current
    var expanded by rememberSaveable { mutableStateOf(!collapseGrouped) }

    val firstItem = updateModelItems.first().item
    val remainingItems = updateModelItems.drop(1)
    val isExpandable = remainingItems.isNotEmpty()

    val chapterRow: @Composable (UpdatesUiModel.Item, Boolean) -> Unit = { modelItem, isFirst ->
        val item = modelItem.item
        ChapterRow(
            update = item.update,
            selected = item.selected,
            readProgress = item.update.lastPageRead.takeIf { !item.update.read && it > 0L }
                ?.let { stringResource(MR.strings.chapter_progress, it + 1) },
            onClick = {
                when {
                    selectionMode -> onUpdateSelected(item, !item.selected, false)
                    else -> onClickUpdate(item)
                }
            },
            onLongClick = {
                if (isFirst) {
                    updateModelItems.forEach {
                        onUpdateSelected(it.item, !it.item.selected, true)
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                } else {
                    onUpdateSelected(item, !item.selected, true)
                }
            },
            onClickCover = if (isFirst) onClickCover else null,
            onDownloadChapter = { action: ChapterDownloadAction ->
                onDownloadChapter(listOf(item), action)
            }.takeIf { !selectionMode },
            downloadStateProvider = item.downloadStateProvider,
            downloadProgressProvider = item.downloadProgressProvider,
            showCover = isFirst,
            showMangaTitle = isFirst,
            showUpdateTime = showUpdateTime,
            compact = compact || !isFirst,
            trailing = if (isFirst && isExpandable) {
                {
                    Row(
                        modifier = Modifier
                            .clickable { expanded = !expanded }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!expanded) {
                            Text(
                                text = "+${remainingItems.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        val painter = rememberAnimatedVectorPainter(
                            AnimatedImageVector.animatedVectorResource(R.drawable.animated_caret_flip),
                            !expanded,
                        )
                        Icon(
                            painter = painter,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            contentDescription = stringResource(
                                if (expanded) MR.strings.action_collapse else MR.strings.action_expand,
                            ),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else {
                null
            },
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        chapterRow(updateModelItems.first(), true)
        if (expanded) {
            remainingItems.forEach { chapterRow(it, false) }
        }
    }
}

@Composable
private fun ChapterRow(
    update: UpdatesWithRelations,
    selected: Boolean,
    readProgress: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickCover: (() -> Unit)?,
    onDownloadChapter: ((ChapterDownloadAction) -> Unit)?,
    // Download Indicator
    downloadStateProvider: () -> Download.State,
    downloadProgressProvider: () -> Int,
    showCover: Boolean,
    showMangaTitle: Boolean,
    showUpdateTime: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val textAlpha = if (update.read) DISABLED_ALPHA else 1f
    val secondaryTextAlpha = textAlpha.coerceAtMost(SECONDARY_ALPHA)
    val updateTime = if (showUpdateTime) update.dateUpload.toUpdateTimeText() else null
    val isLarge = !compact && showMangaTitle

    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectedBackground(selected)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    onLongClick()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                },
            )
            .then(if (isLarge) Modifier.height(LargeItemHeight) else Modifier)
            .padding(
                horizontal = MaterialTheme.padding.medium,
                vertical = if (isLarge) MaterialTheme.padding.small else 3.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCover) {
            MangaCover.Book(
                modifier = if (isLarge) {
                    Modifier.fillMaxHeight()
                } else {
                    Modifier.width(36.dp)
                },
                data = update.coverData,
                onClick = onClickCover,
            )
            Spacer(
                modifier = Modifier.width(
                    if (isLarge) MaterialTheme.padding.medium else 12.dp,
                ),
            )
        } else {
            Spacer(modifier = Modifier.width(48.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            if (showMangaTitle) {
                Text(
                    text = update.mangaTitle,
                    maxLines = if (isLarge) 2 else 1,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isLarge) FontWeight.SemiBold else null,
                    color = LocalContentColor.current.copy(alpha = textAlpha),
                    overflow = TextOverflow.Ellipsis,
                )
                ChapterMetaRow(
                    update = update,
                    readProgress = readProgress,
                    textAlpha = textAlpha,
                    secondaryTextAlpha = secondaryTextAlpha,
                    updateTime = updateTime,
                    primary = false,
                    compact = compact,
                )
            } else {
                ChapterMetaRow(
                    update = update,
                    readProgress = readProgress,
                    textAlpha = textAlpha,
                    secondaryTextAlpha = secondaryTextAlpha,
                    updateTime = updateTime,
                    primary = true,
                    compact = compact,
                )
            }
        }

        trailing?.let {
            Spacer(modifier = Modifier.width(8.dp))
            it()
        }
        ChapterDownloadIndicator(
            enabled = onDownloadChapter != null,
            modifier = Modifier.padding(start = 4.dp),
            downloadStateProvider = downloadStateProvider,
            downloadProgressProvider = downloadProgressProvider,
            onClick = { onDownloadChapter?.invoke(it) },
        )
    }
}

@Composable
private fun ChapterMetaRow(
    update: UpdatesWithRelations,
    readProgress: String?,
    textAlpha: Float,
    secondaryTextAlpha: Float,
    updateTime: String?,
    primary: Boolean,
    compact: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!update.read) {
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.Circle,
                    contentDescription = stringResource(MR.strings.unread),
                    modifier = Modifier
                        .height(8.dp)
                        .padding(end = 4.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            if (update.bookmark) {
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.Bookmark,
                    contentDescription = stringResource(MR.strings.action_filter_bookmarked),
                    modifier = Modifier.height(12.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(2.dp))
            }
            Text(
                text = update.chapterName,
                maxLines = 1,
                style = if (!compact || primary) {
                    MaterialTheme.typography.bodyMedium
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = LocalContentColor.current.copy(alpha = textAlpha),
                overflow = TextOverflow.Ellipsis,
            )
            if (readProgress != null) {
                DotSeparatorText(modifier = Modifier.alpha(secondaryTextAlpha))
                Text(
                    text = readProgress,
                    maxLines = 1,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalContentColor.current.copy(alpha = DISABLED_ALPHA),
                    overflow = TextOverflow.Ellipsis,
                )
            }
            update.scanlator?.let {
                DotSeparatorText(modifier = Modifier.alpha(secondaryTextAlpha))
                Text(
                    text = it,
                    maxLines = 1,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalContentColor.current.copy(alpha = secondaryTextAlpha),
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        updateTime?.let {
            Text(
                text = it,
                maxLines = 1,
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = secondaryTextAlpha),
            )
        }
    }
}

@Composable
private fun Instant?.toUpdateTimeText(): String? {
    this ?: return null
    val zone = TimeZone.currentSystemDefault()
    val dateTime = toLocalDateTime(zone)
    if (dateTime.date != Clock.System.now().toLocalDateTime(zone).date) {
        return relativeDateText(dateTime.date)
    }
    val locale = LocalLocale.current
    val formatter = remember(locale) {
        UiPreferences.timeFormat(TimeFormat.HOURS_12, locale.platformLocale, is24HourSystem = false)
    }
    return toTimestampString(formatter)
}
