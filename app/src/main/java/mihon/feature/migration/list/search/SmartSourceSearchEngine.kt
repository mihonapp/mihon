package mihon.feature.migration.list.search

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.domain.manga.model.toDomainManga
import tachiyomi.domain.manga.model.Manga

class SmartSourceSearchEngine(extraSearchParams: String?) : BaseSmartSearchEngine<SManga>(extraSearchParams) {

    override fun getKey(result: SManga) = result.url

    override fun getTitles(result: SManga) = listOf(result.title) + result.altTitles

    suspend fun search(source: Source, manga: Manga, deepSearchMode: Boolean): Manga? {
        val searchAction = makeSearchAction(source)
        val titles = listOf(manga.title) + manga.altTitles
        val result = if (deepSearchMode) {
            deepSearch(searchAction, titles)
        } else {
            regularSearch(searchAction, titles)
        }
        return result?.toDomainManga(source.id)
    }

    // Sources aren't main-safe: their default implementations block on the network
    private fun makeSearchAction(source: Source): SearchAction<SManga> = { query ->
        withContext(Dispatchers.IO) { source.getSearchManga(1, query, source.getFilterList()).mangas }
    }
}
