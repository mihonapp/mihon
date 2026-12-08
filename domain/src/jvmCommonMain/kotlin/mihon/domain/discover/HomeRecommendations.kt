package mihon.domain.discover

import eu.kanade.tachiyomi.source.model.SManga
import tachiyomi.domain.manga.model.Manga

sealed interface RecommendationTarget {
    /** Opens the entry straight from the source that listed it. */
    data class Source(val sourceId: Long, val manga: SManga) : RecommendationTarget

    /** Comes from outside the installed sources, so it is found through global search. */
    data class Search(val query: String) : RecommendationTarget
}

data class RecommendedItem(
    val title: String,
    val coverUrl: String?,
    val genre: String?,
    val target: RecommendationTarget,
)

/** Why a row is shown; each app words its title in its own language. */
sealed interface RecommendationReason {
    data object Trending : RecommendationReason
    data class BecauseYouRead(val title: String) : RecommendationReason
    data class MoreOfGenre(val genre: String) : RecommendationReason
    data class PopularIn(val sourceName: String) : RecommendationReason
}

/** [items] is null while the row is still loading. */
data class RecommendationRow(val key: String, val reason: RecommendationReason, val items: List<RecommendedItem>?)

/** The genres that appear most often in the library, spelled as the first entry that has them. */
fun topGenres(library: List<Manga>, limit: Int): List<String> {
    val spellings = mutableMapOf<String, String>()
    val counts = mutableMapOf<String, Int>()
    library.forEach { manga ->
        manga.genre.orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.foldedForSearch() }
            .forEach { genre ->
                val folded = genre.foldedForSearch()
                spellings.getOrPut(folded) { genre }
                counts[folded] = (counts[folded] ?: 0) + 1
            }
    }
    return counts.entries
        .sortedByDescending { it.value }
        .take(limit)
        .map { spellings.getValue(it.key) }
}

fun seedTitles(recentTitles: List<String>, limit: Int): List<String> {
    return recentTitles
        .filter { it.isNotBlank() }
        .distinctBy { it.foldedForSearch() }
        .take(limit)
}

/** Drops what is already in the library or hidden by the content filter, and repeats within the row. */
fun visibleRecommendations(
    items: List<RecommendedItem>,
    library: List<Manga>,
    contentFilter: ContentFilterConfig,
): List<RecommendedItem> {
    val ownedEntries = library.mapTo(HashSet()) { it.source to it.url }
    val ownedTitles = library.mapTo(HashSet()) { it.title.foldedForSearch() }
    return items
        .filterNot { item ->
            val target = item.target
            val isOwnedEntry = target is RecommendationTarget.Source &&
                (target.sourceId to target.manga.url) in ownedEntries
            isOwnedEntry || item.title.foldedForSearch() in ownedTitles
        }
        .filterNot { contentFilter.shouldHideManga(it.title, it.genre) }
        .distinctBy { it.title.foldedForSearch() }
}
