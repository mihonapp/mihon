package eu.kanade.presentation.browse.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.CollectionsBookmark
import tachiyomi.domain.manga.model.ContentRating
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.Badge
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun InLibraryBadge(enabled: Boolean) {
    if (enabled) {
        Badge(
            imageVector = MaterialSymbols.Rounded.CollectionsBookmark,
        )
    }
}

/** Shows the entry's language when it differs from its source's. */
@Composable
internal fun LanguageBadge(language: String?, sourceLanguage: String?) {
    if (language == null || language.equals(sourceLanguage, ignoreCase = true)) return
    Badge(
        text = language.uppercase(),
        color = MaterialTheme.colorScheme.tertiary,
        textColor = MaterialTheme.colorScheme.onTertiary,
    )
}

@Composable
internal fun ContentRatingBadge(contentRating: ContentRating?) {
    val label = when (contentRating) {
        ContentRating.Everyone -> MR.strings.content_rating_everyone_short
        ContentRating.Teen -> MR.strings.content_rating_teen_short
        ContentRating.Mature -> MR.strings.content_rating_mature_short
        ContentRating.Adults -> MR.strings.content_rating_adults_short
        null -> return
    }
    Badge(
        text = stringResource(label),
        color = MaterialTheme.colorScheme.tertiary,
        textColor = MaterialTheme.colorScheme.onTertiary,
    )
}
