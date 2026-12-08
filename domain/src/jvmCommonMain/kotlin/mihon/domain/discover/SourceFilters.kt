package mihon.domain.discover

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.coroutines.CancellationException

/**
 * The source's filters with the content filter applied. Some extensions fail to build their filters on desktop
 * (MangaDex reads a bundled file the JVM loader can't find); searching without filters still works for them.
 */
fun CatalogueSource.searchFilters(contentFilter: ContentFilterConfig): FilterList {
    val filters = try {
        getFilterList()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return FilterList()
    }
    contentFilter.applyToFilterList(filters)
    return filters
}
