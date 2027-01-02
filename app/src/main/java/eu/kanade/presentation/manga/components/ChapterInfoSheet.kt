package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.util.rememberNow
import eu.kanade.tachiyomi.data.coil.SourceImage
import eu.kanade.tachiyomi.util.lang.toTimestampString
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Translate
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterStats
import tachiyomi.domain.chapter.model.ChapterThumbnail
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.manga.model.ExtraInfo
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaStats
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsItemsPaddings
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.Instant

internal fun Chapter.hasInfo(manga: Manga): Boolean {
    return thumbnail != null ||
        note != null ||
        stats != ChapterStats() ||
        languageIfOther(manga) != null ||
        contentAccess == ContentAccess.Unlocked ||
        contentAccess.isLockedAt()
}

@Composable
fun ChapterInfoSheet(
    chapter: Chapter,
    manga: Manga,
    isDownloaded: Boolean,
    onLoad: () -> Unit,
    onOpenInWebView: (() -> Unit)?,
    onDismissRequest: () -> Unit,
) {
    val now by rememberNow(enabled = chapter.contentAccess is ContentAccess.Scheduled)
    val isLocked = chapter.contentAccess.isLockedAt(now)
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = MaterialTheme.padding.medium),
        ) {
            Text(
                text = chapterTitle(chapter, manga),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
            )
            Facts(chapter = chapter, manga = manga, now = now)
            if (isLocked && !isDownloaded) {
                Buttons(onLoad = onLoad, onOpenInWebView = onOpenInWebView)
            }
            chapter.note?.let { note ->
                HeadingItem(MR.strings.chapter_info_note)
                SelectionContainer(modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal)) {
                    Text(text = note, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Details(chapter = chapter)
        }
    }
}

@Composable
private fun Buttons(onLoad: () -> Unit, onOpenInWebView: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .padding(horizontal = SettingsItemsPaddings.Horizontal)
            .padding(top = MaterialTheme.padding.small),
    ) {
        if (onOpenInWebView != null) {
            FilledTonalButton(onClick = onOpenInWebView, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(MR.strings.action_open_in_web_view))
            }
        }
        OutlinedButton(onClick = onLoad, modifier = Modifier.fillMaxWidth()) {
            Text(text = stringResource(MR.strings.action_load_anyway))
        }
    }
}

@Composable
private fun Facts(chapter: Chapter, manga: Manga, now: Instant) {
    val language = chapter.languageIfOther(manga)
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = SettingsItemsPaddings.Horizontal)
                .padding(top = MaterialTheme.padding.small),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            chapter.thumbnail?.let { Thumbnail(thumbnail = it, sourceId = manga.source) }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ChapterAccessLabel(contentAccess = chapter.contentAccess, now = now, isShort = false)
                if (chapter.stats != ChapterStats()) {
                    MangaCounts(MangaStats(views = chapter.stats.views, likes = chapter.stats.likes))
                }
                if (language != null) {
                    IconText(
                        icon = MaterialSymbols.Rounded.Translate,
                        text = LocaleHelper.getDisplayName(language),
                    )
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(thumbnail: ChapterThumbnail, sourceId: Long) {
    var aspectRatio by remember(thumbnail) { mutableFloatStateOf(thumbnail.aspectRatio.toFloat()) }
    var isFailed by remember(thumbnail) { mutableStateOf(false) }
    if (isFailed) return
    AsyncImage(
        model = SourceImage(sourceId, thumbnail.url),
        placeholder = PlaceholderPainter,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { state ->
            val image = state.result.image
            aspectRatio = (image.width.toFloat() / image.height).coerceIn(0.5f, 2f)
        },
        onError = { isFailed = true },
        modifier = Modifier
            .height(80.dp)
            .aspectRatio(aspectRatio)
            .clip(MaterialTheme.shapes.small),
    )
}

@Composable
private fun Details(chapter: Chapter) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val dateFormat = remember { context.appGraph.uiPreferences.dateFormat.get() }
    val dateFormatter = remember(dateFormat, locale) { UiPreferences.dateFormat(dateFormat, locale) }

    val details = listOfNotNull(
        chapter.scanlator?.takeIf { it.isNotBlank() }?.let {
            ExtraInfo(
                label = stringResource(
                    if (chapter.scanlators.size > 1) MR.strings.chapter_info_scanlators else MR.strings.scanlator,
                ),
                value = it,
            )
        },
        chapter.dateUpload?.let {
            ExtraInfo(
                label = stringResource(MR.strings.chapter_info_uploaded),
                value = it.toTimestampString(dateFormatter),
            )
        },
    )
    if (details.isNotEmpty()) {
        HeadingItem(MR.strings.manga_details_title)
        ExtraInfoRows(details)
    }
}
