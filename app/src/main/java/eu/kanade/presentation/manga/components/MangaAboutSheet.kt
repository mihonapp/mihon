package eu.kanade.presentation.manga.components

import android.icu.text.CompactDecimalFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.openInBrowser
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.Group
import mihon.icons.materialsymbols.rounded.Visibility
import tachiyomi.domain.manga.model.ContentRating
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaRating
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsItemsPaddings
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun MangaAboutSheet(
    manga: Manga,
    trackerLinks: List<TrackerLink>,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(MR.strings.manga_about),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(
                    horizontal = SettingsItemsPaddings.Horizontal,
                    vertical = MaterialTheme.padding.medium,
                ),
            )
            AboutOverview(manga)
            if (manga.altTitles.isNotEmpty()) {
                HeadingItem(MR.strings.manga_about_alt_titles)
                AltTitles(manga.altTitles)
            }
            if (manga.extraInfo.isNotEmpty()) {
                HeadingItem(MR.strings.manga_about_extra_info)
                manga.extraInfo.forEach { ExtraInfoRow(label = it.label, value = it.value) }
            }
            if (trackerLinks.isNotEmpty()) {
                HeadingItem(MR.strings.manga_about_trackers)
                ChipFlowRow {
                    trackerLinks.forEach { link ->
                        LinkChip(
                            onClick = {
                                if (link.url != null) {
                                    context.openInBrowser(link.url)
                                } else {
                                    context.copyToClipboard(link.name, link.remoteId)
                                }
                            },
                            icon = {
                                Image(
                                    painter = painterResource(link.logo),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(AssistChipDefaults.IconSize)
                                        .clip(MaterialTheme.shapes.extraSmall),
                                )
                            },
                            label = link.name,
                        ) {
                            if (link.url == null) {
                                Text(
                                    text = link.remoteId,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            if (manga.externalLinks.isNotEmpty()) {
                HeadingItem(MR.strings.manga_about_links)
                ChipFlowRow {
                    manga.externalLinks.forEach { link ->
                        LinkChip(
                            onClick = { context.openInBrowser(link.url) },
                            icon = {
                                Icon(
                                    imageVector = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                                )
                            },
                            label = link.label,
                        ) {
                            link.language?.let {
                                Pill(text = it.uppercase(), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutOverview(manga: Manga) {
    val rating = manga.rating
    val stats = listOfNotNull(
        manga.stats.views?.let { views ->
            Stat(
                icon = MaterialSymbols.Rounded.Visibility,
                label = MR.strings.manga_about_views,
                count = views,
            )
        },
        manga.stats.likes?.let { likes ->
            Stat(
                icon = MaterialSymbols.Rounded.Favorite,
                label = MR.strings.manga_about_likes,
                count = likes,
            )
        },
        manga.stats.followers?.let { followers ->
            Stat(
                icon = MaterialSymbols.Rounded.Group,
                label = MR.strings.manga_about_followers,
                count = followers,
            )
        },
    )
    val languageText = languageSummary(manga.language, manga.originalLanguage)
    val hasOtherDetails = manga.contentRating != null || stats.isNotEmpty() || languageText != null
    if (rating == null && !hasOtherDetails) return

    val headerModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = SettingsItemsPaddings.Horizontal)
        .padding(bottom = MaterialTheme.padding.small)
    if (rating != null && !hasOtherDetails) {
        LinearRating(rating = rating, modifier = headerModifier)
        return
    }
    Row(
        modifier = headerModifier,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rating != null) {
            CircularRating(rating)
        }
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
            manga.contentRating?.let { Pill(text = stringResource(it.label)) }
            if (stats.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    stats.forEach { stat ->
                        StatCount(
                            icon = stat.icon,
                            label = stat.label,
                            count = stat.count,
                        )
                    }
                }
            }
            if (languageText != null) {
                Text(
                    text = languageText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CircularRating(rating: MangaRating) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val progressColor = MaterialTheme.colorScheme.primary
    Layout(
        content = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RatingScoreText(rating = rating, style = MaterialTheme.typography.headlineSmall)
                rating.votes?.let { votes ->
                    RatingVotesText(
                        votes = votes,
                        formattedVotes = formatCompactCount(votes.toLong()),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        },
        modifier = Modifier.drawBehind {
            val strokeWidth = RingStrokeWidth.toPx()
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
            drawArc(trackColor, 0f, 360f, false, topLeft, arcSize, style = Stroke(strokeWidth))
            drawArc(
                color = progressColor,
                startAngle = -90f,
                sweepAngle = 360f * rating.fraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(strokeWidth, cap = StrokeCap.Round),
            )
        },
    ) { measurables, constraints ->
        val scorePlaceable = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val scoreDiagonal = hypot(scorePlaceable.width.toFloat(), scorePlaceable.height.toFloat())
        val fittingDiameter = scoreDiagonal + 2 * RingStrokeWidth.toPx()
        val diameter = max(RingMinSize.roundToPx(), fittingDiameter.roundToInt())
        layout(diameter, diameter) {
            scorePlaceable.place((diameter - scorePlaceable.width) / 2, (diameter - scorePlaceable.height) / 2)
        }
    }
}

private data class Stat(
    val icon: ImageVector,
    val label: StringResource,
    val count: Long,
)

private val RingMinSize = 92.dp
private val RingStrokeWidth = 8.dp

@Composable
private fun LinearRating(rating: MangaRating, modifier: Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            RatingScoreText(rating = rating, style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.weight(1f))
            rating.votes?.let { votes ->
                RatingVotesText(
                    votes = votes,
                    formattedVotes = NumberFormat.getIntegerInstance().format(votes),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(rating.fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun RatingScoreText(rating: MangaRating, style: TextStyle) {
    val maxScoreStyle = MaterialTheme.typography.labelLarge.toSpanStyle()
        .copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        text = buildAnnotatedString {
            append(formatRatingScore(rating))
            withStyle(maxScoreStyle) { append("/5") }
        },
        style = style,
    )
}

@Composable
private fun RatingVotesText(votes: Int, formattedVotes: String, style: TextStyle) {
    Text(
        text = pluralStringResource(MR.plurals.manga_rating_votes, votes, formattedVotes),
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AltTitles(titles: List<String>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val isCollapsible = titles.size > COLLAPSED_ALT_TITLE_COUNT
    val visibleTitles = if (expanded || !isCollapsible) {
        titles
    } else {
        titles.take(COLLAPSED_ALT_TITLE_COUNT)
    }
    SelectionContainer {
        Text(
            text = visibleTitles.joinToString("\n"),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(
                horizontal = SettingsItemsPaddings.Horizontal,
                vertical = MaterialTheme.padding.extraSmall,
            ),
        )
    }
    if (isCollapsible) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.padding(horizontal = SettingsItemsPaddings.Horizontal - 12.dp),
        ) {
            Text(
                text = if (expanded) {
                    stringResource(MR.strings.manga_about_show_less)
                } else {
                    stringResource(MR.strings.manga_about_show_all, titles.size)
                },
            )
        }
    }
}

private const val COLLAPSED_ALT_TITLE_COUNT = 3

@Composable
private fun ChipFlowRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SettingsItemsPaddings.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalArrangement = Arrangement.spacedBy(-8.dp),
    ) {
        content()
    }
}

@Composable
private fun LinkChip(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: String,
    trailing: @Composable () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        leadingIcon = icon,
        label = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                trailing()
            }
        },
    )
}

@Composable
internal fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    icon: ImageVector? = null,
) {
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    Row(
        modifier = modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(text = text, style = style, color = contentColor)
    }
}

@Immutable
data class TrackerLink(
    val name: String,
    @DrawableRes val logo: Int,
    val remoteId: String,
    val url: String?,
)

@Composable
internal fun StatCount(icon: ImageVector, label: StringResource, count: Long) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(label),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = formatCompactCount(count),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun ExtraInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SettingsItemsPaddings.Horizontal, vertical = MaterialTheme.padding.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(128.dp),
        )
        SelectionContainer {
            Text(text = value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal val MangaRating.fraction: Float
    get() = score / 100f

internal fun formatRatingScore(rating: MangaRating): String = "%.1f".format(rating.score / 20.0)

internal fun languageDisplayName(tag: String): String = languageDisplayNameOrNull(tag) ?: tag

private fun languageDisplayNameOrNull(tag: String): String? {
    val displayName = Locale.forLanguageTag(tag).getDisplayName(Locale.getDefault())
    return displayName.takeIf { it.isNotBlank() && it != tag }
}

internal fun isSameLanguage(firstTag: String, secondTag: String): Boolean {
    val firstLanguage = Locale.forLanguageTag(firstTag).language
    val secondLanguage = Locale.forLanguageTag(secondTag).language
    return firstLanguage == secondLanguage
}

@Composable
private fun languageSummary(entryLanguage: String?, originalLanguage: String?): String? {
    val entryLanguageName = entryLanguage?.let(::languageDisplayNameOrNull)
    val originalLanguageName = originalLanguage?.let(::languageDisplayNameOrNull)
    return when {
        entryLanguageName == null && originalLanguageName == null -> null
        originalLanguageName == null -> entryLanguageName
        entryLanguageName == null -> stringResource(MR.strings.manga_about_originally, originalLanguageName)
        else -> {
            if (isSameLanguage(entryLanguage, originalLanguage)) {
                stringResource(MR.strings.manga_about_original_language, entryLanguageName)
            } else {
                stringResource(MR.strings.manga_about_translated, entryLanguageName, originalLanguageName)
            }
        }
    }
}

internal fun formatCompactCount(count: Long): String =
    CompactDecimalFormat.getInstance(Locale.getDefault(), CompactDecimalFormat.CompactStyle.SHORT).format(count)

internal val ContentRating.label: StringResource
    get() = when (this) {
        ContentRating.Everyone -> MR.strings.content_rating_everyone
        ContentRating.Teen -> MR.strings.content_rating_teen
        ContentRating.Mature -> MR.strings.content_rating_mature
        ContentRating.Adults -> MR.strings.content_rating_adults
    }
