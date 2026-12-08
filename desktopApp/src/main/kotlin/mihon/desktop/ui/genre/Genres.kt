package mihon.desktop.ui.genre

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import mihon.desktop.ui.language.sortedByLanguage
import mihon.desktop.ui.util.ContentFilterConfig
import mihon.desktop.ui.util.foldedForSearch
import mihon.desktop.ui.util.searchFilters
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.source.local.LocalSource

fun favoriteGenresPreference(preferenceStore: PreferenceStore): Preference<List<String>> {
    return preferenceStore.getObjectFromString(
        key = "desktop_favorite_genres",
        defaultValue = emptyList(),
        // Genre names can hold commas, never line breaks.
        serializer = { genres -> genres.joinToString("\n") },
        deserializer = { saved -> saved.split("\n").filter { it.isNotBlank() } },
    )
}

fun List<String>.containsGenre(genre: String): Boolean {
    val folded = genre.foldedForSearch()
    return any { it.foldedForSearch() == folded }
}

/** Adds [genre] to the favorites, or takes it out when it is already there. */
fun toggledFavorite(favorites: List<String>, genre: String): List<String> {
    val trimmed = genre.trim()
    if (trimmed.isEmpty()) return favorites
    return if (favorites.containsGenre(trimmed)) {
        favorites.filterNot { it.foldedForSearch() == trimmed.foldedForSearch() }
    } else {
        favorites + trimmed
    }
}

/** Favorites first, then the genres read most, without repeats. */
fun mergeGenres(favorites: List<String>, fromLibrary: List<String>, limit: Int): List<String> {
    return (favorites + fromLibrary)
        .distinctBy { it.foldedForSearch() }
        .take(limit)
}

/** Includes the source's own filter for [genre], if it has one. Returns whether it found it. */
fun includeGenreFilter(filters: FilterList, genre: String): Boolean {
    return filters.any { includeGenre(it, genre.foldedForSearch()) }
}

private fun includeGenre(filter: Filter<*>, foldedGenre: String): Boolean {
    return when (filter) {
        is Filter.TriState -> {
            val matches = filter.name.trim().foldedForSearch() == foldedGenre
            if (matches) filter.state = Filter.TriState.STATE_INCLUDE
            matches
        }

        is Filter.CheckBox -> {
            val matches = filter.name.trim().foldedForSearch() == foldedGenre
            if (matches) filter.state = true
            matches
        }

        is Filter.Group<*> -> filter.state.any { it is Filter<*> && includeGenre(it, foldedGenre) }
        else -> false
    }
}

suspend fun CatalogueSource.searchGenre(genre: String, page: Int, contentFilter: ContentFilterConfig): MangasPage {
    val filters = searchFilters(contentFilter)
    // Without a genre filter, searching the genre's name is the closest the source offers.
    val query = if (includeGenreFilter(filters, genre)) "" else genre
    return getSearchManga(page, query, filters)
}

/** Installed catalogues a reader can browse, preferred languages first. */
fun browsableSources(
    sources: List<Source>,
    languagePriority: List<String>,
    contentFilter: ContentFilterConfig,
): List<CatalogueSource> {
    return sources
        .filterIsInstance<CatalogueSource>()
        .filterNot { it.id == LocalSource.ID || contentFilter.shouldHideExtension(false, it.name) }
        .sortedByLanguage(languagePriority) { it.lang }
}
