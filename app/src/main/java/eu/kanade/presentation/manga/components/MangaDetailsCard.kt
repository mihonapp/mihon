package eu.kanade.presentation.manga.components

import android.icu.text.CompactDecimalFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.KeyboardArrowRight
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.Group
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.Translate
import mihon.icons.materialsymbols.rounded.Visibility
import mihon.icons.materialsymbols.roundedfilled.Star
import tachiyomi.domain.manga.model.ContentRating
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaRating
import tachiyomi.domain.manga.model.MangaStats
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import java.util.Locale

@Composable
fun MangaDetailsCard(
    manga: Manga,
    onClick: () -> Unit,
) {
    val rating = manga.rating
    val contentRating = manga.contentRating
    val originalLanguage = manga.originalLanguageName.takeIf { manga.isTranslated }
    val hasLinks = manga.externalLinks.isNotEmpty() || manga.trackers.isNotEmpty()

    val isRated = rating != null || contentRating != null
    val hasFacts = isRated || originalLanguage != null
    if (!hasFacts && manga.stats == MangaStats() && !hasLinks && manga.extraInfo.isEmpty()) return

    val isEndFree = !isRated || originalLanguage == null
    val votes = rating?.votes.takeIf { isEndFree }
    val counts = if (hasFacts) {
        MangaStats(views = manga.stats.views.takeIf { isEndFree && votes == null })
    } else {
        manga.stats
    }
    val hasMore = hasLinks ||
        manga.altTitles.isNotEmpty() ||
        manga.extraInfo.isNotEmpty() ||
        manga.originalLanguageName != originalLanguage ||
        rating?.votes != votes ||
        manga.stats != counts

    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.extraSmall)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .then(if (hasMore) Modifier.clickable(onClick = onClick) else Modifier)
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = if (hasMore) 8.dp else 16.dp),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                isRated -> {
                    if (rating != null) RatingScore(rating)
                    if (contentRating != null) {
                        val label = stringResource(contentRating.labelRes)
                        ContentRatingLabel(
                            contentRating = contentRating,
                            text = stringResource(contentRating.symbolRes),
                            modifier = Modifier.clearAndSetSemantics {
                                if (rating != null) contentDescription = label
                            },
                        )
                        if (rating == null) Text(text = label)
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        when {
                            originalLanguage != null -> {
                                val label = stringResource(MR.strings.manga_details_translated_from, originalLanguage)
                                IconText(
                                    icon = MaterialSymbols.Rounded.Translate,
                                    text = originalLanguage,
                                    modifier = Modifier.clearAndSetSemantics {
                                        contentDescription = label
                                    },
                                )
                            }
                            votes != null -> Text(text = votesText(votes))
                            else -> MangaCounts(counts)
                        }
                    }
                }
                originalLanguage != null -> {
                    IconText(
                        icon = MaterialSymbols.Rounded.Translate,
                        text = stringResource(MR.strings.manga_details_translated_from, originalLanguage),
                        modifier = Modifier.weight(1f),
                    )
                    MangaCounts(counts)
                }
                counts != MangaStats() -> MangaCounts(counts, modifier = Modifier.weight(1f))
                hasLinks -> IconText(
                    icon = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                    text = linksText(linkCount = manga.externalLinks.size, trackerCount = manga.trackers.size),
                    modifier = Modifier.weight(1f),
                )
                else -> IconText(
                    icon = MaterialSymbols.Rounded.Info,
                    text = stringResource(MR.strings.manga_details_extra_info),
                    modifier = Modifier.weight(1f),
                )
            }
            if (hasMore) {
                Icon(
                    imageVector = MaterialSymbols.AutoMirroredRounded.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
internal fun RatingScore(rating: MangaRating) {
    val scoreStyle = SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MaterialSymbols.RoundedFilled.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = buildAnnotatedString {
                withStyle(scoreStyle) { append("%.1f".format(rating.score / 20.0)) }
                append("/5")
            },
        )
    }
}

@Composable
internal fun votesText(votes: Int): String {
    return pluralStringResource(MR.plurals.num_votes, count = votes, formatCompactCount(votes.toLong()))
}

@Composable
internal fun ContentRatingLabel(
    contentRating: ContentRating,
    text: String,
    modifier: Modifier = Modifier,
) {
    val (color, textColor) = contentRating.colors
    Box(
        modifier = modifier
            .background(color = color, shape = MaterialTheme.shapes.extraSmall)
            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
            .padding(horizontal = MaterialTheme.padding.extraSmall),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            maxLines = 1,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun MangaCounts(
    stats: MangaStats,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        stats.views?.let {
            Count(MaterialSymbols.Rounded.Visibility, MR.strings.manga_details_views, it)
        }
        stats.likes?.let {
            Count(MaterialSymbols.Rounded.Favorite, MR.strings.manga_details_likes, it)
        }
        stats.followers?.let {
            Count(MaterialSymbols.Rounded.Group, MR.strings.manga_details_followers, it)
        }
    }
}

@Composable
private fun Count(
    icon: ImageVector,
    labelRes: StringResource,
    count: Long,
) {
    IconText(icon = icon, text = formatCompactCount(count), iconLabel = stringResource(labelRes))
}

@Composable
internal fun IconText(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    iconLabel: String? = null,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = iconLabel,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
        )
    }
}

@Composable
private fun linksText(linkCount: Int, trackerCount: Int): String {
    return listOfNotNull(
        if (linkCount > 0) pluralStringResource(MR.plurals.num_links, linkCount, linkCount) else null,
        if (trackerCount > 0) pluralStringResource(MR.plurals.num_trackers, trackerCount, trackerCount) else null,
    )
        .joinToString(" · ")
}

@Composable
private fun formatCompactCount(count: Long): String {
    val locale = LocalLocale.current.platformLocale
    val formatter = remember(locale) {
        CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
    }
    return formatter.format(count)
}

internal val Manga.originalLanguageName: String?
    get() = originalLanguage?.let(LocaleHelper::getDisplayName)?.ifEmpty { null }

internal val Manga.isTranslated: Boolean
    get() {
        val original = originalLanguage ?: return false
        val language = language?.takeIf { it != "mul" } ?: return false
        return original.toLanguageCode() != language.toLanguageCode()
    }

private fun String.toLanguageCode(): String = Locale.forLanguageTag(this).language

internal val ContentRating.labelRes: StringResource
    get() = when (this) {
        ContentRating.Everyone -> MR.strings.content_rating_everyone
        ContentRating.Teen -> MR.strings.content_rating_teen
        ContentRating.Mature -> MR.strings.content_rating_mature
        ContentRating.Adults -> MR.strings.content_rating_adults
    }

internal val ContentRating.colors: Pair<Color, Color>
    get() = when (this) {
        ContentRating.Everyone -> Color(0xFF2E7D32) to Color.White
        ContentRating.Teen -> Color(0xFFF2C230) to Color(0xFF1B1B1F)
        ContentRating.Mature -> Color(0xFFB45309) to Color.White
        ContentRating.Adults -> Color(0xFFB3261E) to Color.White
    }

internal val ContentRating.symbolRes: StringResource
    get() = when (this) {
        ContentRating.Everyone -> MR.strings.content_rating_everyone_symbol
        ContentRating.Teen -> MR.strings.content_rating_teen_symbol
        ContentRating.Mature -> MR.strings.content_rating_mature_symbol
        ContentRating.Adults -> MR.strings.content_rating_adults_symbol
    }
