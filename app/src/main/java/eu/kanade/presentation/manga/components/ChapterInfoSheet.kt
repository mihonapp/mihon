package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.util.rememberNow
import eu.kanade.tachiyomi.data.coil.SourceImage
import eu.kanade.tachiyomi.util.lang.toTimestampString
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.Lock
import mihon.icons.materialsymbols.rounded.LockOpenRight
import mihon.icons.materialsymbols.rounded.MusicNote
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.Visibility
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsItemsPaddings
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun ChapterInfoSheet(
    chapter: Chapter,
    source: Long,
    onReadAnyway: (() -> Unit)?,
    onDismissRequest: () -> Unit,
) {
    val now by rememberNow()
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = MaterialTheme.padding.small),
        ) {
            Text(
                text = chapter.name,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(
                    horizontal = SettingsItemsPaddings.Horizontal,
                    vertical = MaterialTheme.padding.medium,
                ),
            )
            ChapterOverview(chapter = chapter, source = source)
            if (onReadAnyway != null && chapter.contentAccess.isLockedAt(now)) {
                FilledTonalButton(
                    onClick = {
                        onDismissRequest()
                        onReadAnyway()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = SettingsItemsPaddings.Horizontal,
                            vertical = MaterialTheme.padding.small,
                        ),
                ) {
                    Text(text = stringResource(MR.strings.chapter_read_anyway))
                }
            }
            chapter.note?.let { note ->
                HeadingItem(MR.strings.chapter_info_note)
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(
                        horizontal = SettingsItemsPaddings.Horizontal,
                        vertical = MaterialTheme.padding.extraSmall,
                    ),
                )
            }
            ChapterDetails(chapter)
        }
    }
}

@Composable
private fun ChapterOverview(chapter: Chapter, source: Long) {
    val access = chapter.contentAccess
    val hasPills = access != ContentAccess.Open || chapter.hasMusic
    val language = chapter.language?.let(::languageDisplayName)
    val thumbnail = chapter.thumbnail
    val hasCounts = chapter.stats.views != null || chapter.stats.likes != null
    if (thumbnail == null && !hasPills && !hasCounts && language == null) return

    val counts: @Composable () -> Unit = {
        chapter.stats.views?.let { views ->
            StatCount(
                icon = MaterialSymbols.Rounded.Visibility,
                label = MR.strings.manga_about_views,
                count = views,
            )
        }
        chapter.stats.likes?.let { likes ->
            StatCount(
                icon = MaterialSymbols.Rounded.Favorite,
                label = MR.strings.manga_about_likes,
                count = likes,
            )
        }
    }
    val languageText: @Composable () -> Unit = {
        if (language != null) {
            Text(
                text = language,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SettingsItemsPaddings.Horizontal)
            .padding(bottom = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumbnail != null) {
            AsyncImage(
                model = SourceImage(source, thumbnail.url),
                placeholder = ColorPainter(Color(0x1F888888)),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .sizeIn(maxWidth = 120.dp, maxHeight = 96.dp)
                    .aspectRatio(thumbnail.aspectRatio.toFloat())
                    .clip(MaterialTheme.shapes.small),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
            if (hasPills) {
                AccessPills(chapter)
            }
            if (thumbnail != null) {
                if (hasCounts) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { counts() }
                }
                languageText()
            } else if (hasCounts || language != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    counts()
                    languageText()
                }
            }
        }
    }
}

@Composable
private fun AccessPills(chapter: Chapter) {
    val now by rememberNow()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (val access = chapter.contentAccess) {
            ContentAccess.Open -> {}
            ContentAccess.Unlocked -> Pill(
                text = stringResource(MR.strings.chapter_unlocked),
                icon = MaterialSymbols.Rounded.LockOpenRight,
            )
            ContentAccess.Locked -> Pill(
                text = stringResource(MR.strings.chapter_locked),
                icon = MaterialSymbols.Rounded.Lock,
            )
            is ContentAccess.Scheduled -> {
                if (access.isLockedAt(now)) {
                    Pill(
                        text = stringResource(MR.strings.chapter_free_in, unlockWaitText(access.unlockAt, now)),
                        icon = MaterialSymbols.Rounded.Schedule,
                    )
                }
            }
        }
        if (chapter.hasMusic) {
            Pill(
                text = stringResource(MR.strings.chapter_music),
                icon = MaterialSymbols.Rounded.MusicNote,
            )
        }
    }
}

@Composable
private fun ChapterDetails(chapter: Chapter) {
    val locale = LocalLocale.current.platformLocale
    val unlockAt = (chapter.contentAccess as? ContentAccess.Scheduled)?.unlockAt
    val rows = listOfNotNull(
        unlockAt?.let { instant ->
            val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT)
            stringResource(MR.strings.chapter_info_free_from) to instant.toTimestampString(formatter.withLocale(locale))
        },
        chapter.scanlator?.takeIf { it.isNotBlank() }?.let { scanlator ->
            stringResource(MR.strings.scanlator) to scanlator
        },
        chapter.dateUpload?.let { instant ->
            val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
            stringResource(MR.strings.chapter_info_uploaded) to instant.toTimestampString(formatter.withLocale(locale))
        },
    )
    if (rows.isEmpty()) return

    HeadingItem(MR.strings.chapter_info_details)
    rows.forEach { (label, value) -> ExtraInfoRow(label = label, value = value) }
}
