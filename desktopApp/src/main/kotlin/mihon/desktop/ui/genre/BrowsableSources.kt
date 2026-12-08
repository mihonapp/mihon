package mihon.desktop.ui.genre

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import mihon.domain.discover.ContentFilterConfig
import mihon.domain.discover.sortedByLanguage
import tachiyomi.source.local.LocalSource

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
