package eu.kanade.presentation.track

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import eu.kanade.presentation.track.components.TrackLogoIcon
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.ui.manga.track.TrackItem
import eu.kanade.tachiyomi.util.system.copyToClipboard
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toJavaLocalDate
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.CalendarMonth
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.MoreVert
import mihon.icons.materialsymbols.rounded.Star
import mihon.icons.materialsymbols.roundedfilled.Star
import mihon.icons.materialsymbols.roundedfilled.VisibilityOff
import tachiyomi.domain.track.model.Track
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.LocalSheetOpened
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import java.time.format.DateTimeFormatter

@Composable
fun TrackInfoDialogHome(
    trackItems: List<TrackItem>,
    dateFormat: DateTimeFormatter,
    onStatusClick: (TrackItem) -> Unit,
    onVolumeClick: (TrackItem) -> Unit,
    onChapterClick: (TrackItem) -> Unit,
    onScoreClick: (TrackItem) -> Unit,
    onStartDateEdit: (TrackItem) -> Unit,
    onEndDateEdit: (TrackItem) -> Unit,
    onNewSearch: (TrackItem) -> Unit,
    onOpenInBrowser: (TrackItem) -> Unit,
    onRemoved: (TrackItem) -> Unit,
    onCopyLink: (TrackItem) -> Unit,
    onTogglePrivate: (TrackItem) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardColor = if (colorScheme.surface.luminance() > 0.5f) {
        colorScheme.surface
    } else {
        colorScheme.surfaceContainerHighest
    }
    Column(
        modifier = Modifier
            .then(if (LocalSheetOpened.current) Modifier.animateContentSize() else Modifier)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .windowInsetsPadding(WindowInsets.systemBars),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        trackItems.forEach { item ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cardColor,
                contentColor = colorScheme.onSurfaceVariant,
            ) {
                if (item.track != null) {
                    TrackInfoItem(
                        track = item.track,
                        tracker = item.tracker,
                        dateFormat = dateFormat,
                        onStatusClick = { onStatusClick(item) },
                        onVolumeClick = { onVolumeClick(item) },
                        onChapterClick = { onChapterClick(item) },
                        onScoreClick = { onScoreClick(item) },
                        onStartDateClick = { onStartDateEdit(item) },
                        onEndDateClick = { onEndDateEdit(item) },
                        onNewSearch = { onNewSearch(item) },
                        onOpenInBrowser = { onOpenInBrowser(item) },
                        onRemoved = { onRemoved(item) },
                        onCopyLink = { onCopyLink(item) },
                        onTogglePrivate = { onTogglePrivate(item) },
                    )
                } else {
                    TrackInfoItemEmpty(
                        tracker = item.tracker,
                        onNewSearch = { onNewSearch(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackInfoItem(
    track: Track,
    tracker: Tracker,
    dateFormat: DateTimeFormatter,
    onStatusClick: () -> Unit,
    onVolumeClick: () -> Unit,
    onChapterClick: () -> Unit,
    onScoreClick: () -> Unit,
    onStartDateClick: () -> Unit,
    onEndDateClick: () -> Unit,
    onNewSearch: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onRemoved: () -> Unit,
    onCopyLink: () -> Unit,
    onTogglePrivate: () -> Unit,
) {
    val context = LocalContext.current
    val status = tracker.getStatus(track.status)
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BadgedBox(
                badge = {
                    if (track.private) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.absoluteOffset(x = (-5).dp),
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.RoundedFilled.VisibilityOff,
                                contentDescription = stringResource(MR.strings.tracked_privately),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                },
            ) {
                TrackLogoIcon(
                    tracker = tracker,
                    size = LogoSize,
                    onClick = onOpenInBrowser,
                    onLongClick = onCopyLink,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = track.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = onNewSearch,
                            onLongClick = { context.copyToClipboard(track.title, track.title) },
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                    Row(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .clickable(onClick = onStatusClick),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = status?.let { stringResource(it) }.orEmpty(),
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Icon(
                            imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            TrackInfoItemMenu(
                onOpenInBrowser = onOpenInBrowser,
                onRemoved = onRemoved,
                onCopyLink = onCopyLink,
                private = track.private,
                onTogglePrivate = onTogglePrivate.takeIf { tracker.supportsPrivateTracking },
            )
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 8.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (tracker.supportsVolumes) {
                TrackProgress(
                    label = stringResource(MR.strings.track_volume),
                    read = track.lastReadVolume.toInt(),
                    total = track.totalVolumes,
                    onClick = onVolumeClick,
                )
            }
            TrackProgress(
                label = stringResource(MR.strings.track_chapter),
                read = track.lastReadChapter.toInt(),
                total = track.totalChapters,
                onClick = onChapterClick,
            )
            if (tracker.getScoreList().isNotEmpty()) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    TrackScore(
                        score = tracker.displayScore(track).takeIf { track.score != 0.0 },
                        onClick = onScoreClick,
                    )
                }
            }
        }

        if (tracker.supportsReadingDates) {
            val timeZone = TimeZoneContext.System.currentTimeZone()
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                TrackDateBox(
                    label = stringResource(MR.strings.track_started_reading_date),
                    date = track.startDate?.toLocalDate(timeZone)?.toJavaLocalDate()?.let(dateFormat::format),
                    onClick = onStartDateClick,
                    modifier = Modifier.weight(1f),
                )
                TrackDateBox(
                    label = stringResource(MR.strings.track_finished_reading_date),
                    date = track.finishDate?.toLocalDate(timeZone)?.toJavaLocalDate()?.let(dateFormat::format),
                    onClick = onEndDateClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TrackProgress(
    label: String,
    read: Int,
    total: Long,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        TrackValueBox(isSet = read > 0) {
            Text(
                text = if (read > 0) "$read" else "–",
                fontWeight = FontWeight.SemiBold.takeIf { read > 0 },
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (total > 0) {
            Text(text = "/ $total", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun TrackScore(
    score: String?,
    onClick: () -> Unit,
) {
    TrackValueBox(isSet = score != null, onClick = onClick) {
        if (score == null || '★' !in score) {
            Icon(
                imageVector = if (score != null) MaterialSymbols.RoundedFilled.Star else MaterialSymbols.Rounded.Star,
                contentDescription = stringResource(MR.strings.score).takeIf { score != null },
                modifier = Modifier.size(16.dp),
                tint = if (score != null) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
        if (score != null) {
            Text(text = score, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
        } else {
            Text(text = stringResource(MR.strings.score), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun TrackDateBox(
    label: String,
    date: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TrackValueBox(
        isSet = date != null,
        modifier = modifier.fillMaxHeight(),
        onClick = onClick,
        minHeight = 44.dp,
        horizontalPadding = 12.dp,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = MaterialSymbols.Rounded.CalendarMonth,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = if (date != null) {
                    MaterialTheme.typography.labelSmall
                } else {
                    MaterialTheme.typography.bodyMedium
                },
            )
            if (date != null) Text(text = date, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun TrackValueBox(
    isSet: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = 28.dp,
    horizontalPadding: Dp = 8.dp,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    content: @Composable RowScope.() -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    CompositionLocalProvider(
        LocalContentColor provides if (isSet) colorScheme.onSurface else colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = modifier
                .clip(shape)
                .then(
                    if (isSet) {
                        Modifier.background(colorScheme.primary.copy(alpha = 0.14f))
                    } else {
                        Modifier.border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f), shape)
                    },
                )
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .defaultMinSize(minWidth = 32.dp, minHeight = minHeight)
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

private val LogoSize = 40.dp

@Composable
private fun TrackInfoItemEmpty(
    tracker: Tracker,
    onNewSearch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onNewSearch)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackLogoIcon(tracker = tracker, size = LogoSize)
        Text(
            text = stringResource(MR.strings.add_tracking),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun TrackInfoItemMenu(
    onOpenInBrowser: () -> Unit,
    onRemoved: () -> Unit,
    onCopyLink: () -> Unit,
    private: Boolean,
    onTogglePrivate: (() -> Unit)?,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.wrapContentSize(Alignment.TopStart)) {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = MaterialSymbols.Rounded.MoreVert,
                contentDescription = stringResource(MR.strings.label_more),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.action_open_in_browser)) },
                onClick = {
                    onOpenInBrowser()
                    expanded = false
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.action_copy_link)) },
                onClick = {
                    onCopyLink()
                    expanded = false
                },
            )
            if (onTogglePrivate != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (private) {
                                    MR.strings.action_toggle_private_off
                                } else {
                                    MR.strings.action_toggle_private_on
                                },
                            ),
                        )
                    },
                    onClick = {
                        onTogglePrivate()
                        expanded = false
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.action_remove)) },
                onClick = {
                    onRemoved()
                    expanded = false
                },
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun TrackInfoDialogHomePreviews(
    @PreviewParameter(TrackInfoDialogHomePreviewProvider::class)
    content: @Composable () -> Unit,
) {
    TachiyomiPreviewTheme {
        Surface {
            content()
        }
    }
}
