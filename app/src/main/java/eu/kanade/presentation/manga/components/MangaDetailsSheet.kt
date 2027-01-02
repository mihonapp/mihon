package eu.kanade.presentation.manga.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.tachiyomi.util.system.LocaleHelper
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.openInBrowser
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import tachiyomi.domain.manga.model.ExternalLink
import tachiyomi.domain.manga.model.ExtraInfo
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaStats
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsItemsPaddings
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun MangaDetailsSheet(
    manga: Manga,
    onDismissRequest: () -> Unit,
) {
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = MaterialTheme.padding.medium),
        ) {
            Text(
                text = stringResource(MR.strings.manga_details_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
            )
            Facts(manga)
            if (manga.altTitles.isNotEmpty()) {
                HeadingItem(MR.strings.manga_details_alt_titles)
                AltTitles(manga.altTitles)
            }
            if (manga.extraInfo.isNotEmpty()) {
                HeadingItem(MR.strings.manga_details_extra_info)
                ExtraInfoRows(manga.extraInfo)
            }
            if (manga.externalLinks.isNotEmpty()) {
                HeadingItem(MR.strings.manga_details_links)
                LinkChips(manga.externalLinks)
            }
            if (manga.trackers.isNotEmpty()) {
                HeadingItem(MR.strings.label_tracker_section)
                TrackerChips(manga.trackers)
            }
        }
    }
}

@Composable
private fun Facts(manga: Manga) {
    val rating = manga.rating
    val contentRating = manga.contentRating
    val languageText = languageText(manga)
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
    ) {
        if (rating != null || manga.stats != MangaStats()) {
            FlowRow(
                modifier = Modifier
                    .padding(horizontal = SettingsItemsPaddings.Horizontal)
                    .padding(top = MaterialTheme.padding.small),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (rating != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                            RatingScore(rating)
                        }
                        rating.votes?.let { Text(text = votesText(it)) }
                    }
                }
                MangaCounts(manga.stats)
            }
        }
        if (contentRating != null || languageText != null) {
            Row(
                modifier = Modifier
                    .padding(horizontal = SettingsItemsPaddings.Horizontal)
                    .padding(top = MaterialTheme.padding.small),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (contentRating != null) {
                    ContentRatingLabel(contentRating, text = stringResource(contentRating.labelRes))
                }
                if (languageText != null) Text(text = languageText)
            }
        }
    }
}

@Composable
private fun languageText(manga: Manga): String? {
    val originalLanguage = manga.originalLanguageName ?: return null
    val language = manga.language?.takeIf { it != "mul" }
        ?.let(LocaleHelper::getDisplayName)
        ?.ifEmpty { null }
    return when {
        language == null -> stringResource(MR.strings.manga_details_originally, originalLanguage)
        manga.isTranslated -> stringResource(MR.strings.manga_details_translated, language, originalLanguage)
        else -> stringResource(MR.strings.manga_details_original_language, language)
    }
}

@Composable
private fun AltTitles(altTitles: List<String>) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val visibleTitles = if (isExpanded) altTitles else altTitles.take(COLLAPSED_ALT_TITLES)
    SelectionContainer(modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            visibleTitles.forEach { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (altTitles.size > COLLAPSED_ALT_TITLES) {
        TextButton(
            onClick = { isExpanded = !isExpanded },
            modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal - 12.dp),
        ) {
            Text(
                text = if (isExpanded) {
                    stringResource(MR.strings.manga_info_collapse)
                } else {
                    stringResource(MR.strings.manga_details_show_all, altTitles.size)
                },
            )
        }
    }
}

@Composable
internal fun ExtraInfoRows(extraInfo: List<ExtraInfo>) {
    SelectionContainer(modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal)) {
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
            extraInfo.forEach {
                Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium)) {
                    Text(
                        text = it.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.width(112.dp),
                    )
                    Text(text = it.value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun LinkChips(links: List<ExternalLink>) {
    val context = LocalContext.current
    ChipRow {
        links.forEach { link ->
            DetailsChip(
                label = link.label,
                detail = link.language?.let {
                    LocaleHelper.getShortDisplayName(it, uppercase = true)
                },
                onClick = { context.openInBrowser(link.url) },
            )
        }
    }
}

@Composable
private fun TrackerChips(trackers: Map<MangaTracker, String>) {
    val context = LocalContext.current
    val trackerManager = remember { context.appGraph.trackerManager }
    ChipRow {
        trackers.forEach { (mangaTracker, id) ->
            val tracker = mangaTracker.trackerId?.let(trackerManager::get)
            val name = when (mangaTracker) {
                MangaTracker.AnimePlanet -> "Anime-Planet"
                else -> tracker?.name ?: mangaTracker.name
            }
            val url = tracker?.mangaUrl(id) ?: mangaTracker.pageUrl(id)
            DetailsChip(
                label = name,
                detail = id.takeIf { url == null },
                onClick = {
                    if (url != null) context.openInBrowser(url) else context.copyToClipboard(name, id)
                },
                logo = tracker?.getLogo(),
            )
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalArrangement = Arrangement.spacedBy(-MaterialTheme.padding.small),
    ) {
        content()
    }
}

@Composable
private fun DetailsChip(
    label: String,
    detail: String?,
    onClick: () -> Unit,
    @DrawableRes logo: Int? = null,
) {
    AssistChip(
        onClick = onClick,
        label = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (detail != null) {
                    Text(
                        text = detail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        },
        leadingIcon = {
            if (logo != null) {
                Image(
                    painter = painterResource(logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(AssistChipDefaults.IconSize)
                        .clip(MaterialTheme.shapes.extraSmall),
                )
            } else {
                Icon(
                    imageVector = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                )
            }
        },
    )
}

private fun MangaTracker.pageUrl(id: String): String? = when (this) {
    MangaTracker.AnimePlanet -> "https://www.anime-planet.com/manga/$id"
    MangaTracker.NovelUpdates -> "https://www.novelupdates.com/series/$id/"
    else -> null
}

private const val COLLAPSED_ALT_TITLES = 4
