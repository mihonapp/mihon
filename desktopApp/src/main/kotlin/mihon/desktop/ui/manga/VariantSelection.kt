package mihon.desktop.ui.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.language.MangaRef
import mihon.desktop.ui.language.MangaVariant
import mihon.desktop.ui.language.MangaVariantLinks
import mihon.desktop.ui.language.languageDisplayName
import mihon.desktop.ui.language.languagePriorityPreference
import mihon.desktop.ui.language.pickVariant
import mihon.desktop.ui.language.sortedByLanguage
import mihon.desktop.ui.language.titleKey
import mihon.desktop.ui.util.saveNetworkManga
import tachiyomi.source.local.LocalSource

/** The sources of the opened manga and which one the chapter list shows. */
class VariantSelection(
    val variants: List<MangaVariant>,
    val selected: MangaVariant?,
    val withoutChapters: Set<Long>,
    val select: (MangaVariant) -> Unit,
    val markWithoutChapters: (Long) -> Unit,
)

@Composable
fun rememberVariantSelection(container: DesktopAppContainer, openedMangaId: Long): VariantSelection {
    val links = remember(container) { MangaVariantLinks(container.preferenceStore) }
    val priorityPref = remember(container) { languagePriorityPreference(container.preferenceStore) }
    val priority by priorityPref.changes().collectAsState(initial = priorityPref.get())

    val variants by produceState(emptyList<MangaVariant>(), openedMangaId) {
        val opened = container.mangaRepository.getMangaById(openedMangaId)
        val openedRef = MangaRef(opened.source, opened.url)
        combine(links.groupPreference(openedRef).changes(), container.sourceManager.sources) { _, _ -> }
            .collect { value = loadVariants(container, listOf(openedRef) + links.group(openedRef)) }
    }

    var picked by remember(openedMangaId) { mutableStateOf<MangaRef?>(null) }
    var withoutChapters by remember(openedMangaId) { mutableStateOf(emptySet<Long>()) }
    val chosen = picked ?: variants.firstOrNull()?.let { links.chosen(it.ref) }
    val ordered = variants.sortedByLanguage(priority) { it.lang }

    return VariantSelection(
        variants = ordered,
        selected = pickVariant(variants, priority, chosen, withoutChapters),
        withoutChapters = withoutChapters,
        select = { variant ->
            links.choose(variant.ref)
            picked = variant.ref
        },
        markWithoutChapters = { mangaId -> withoutChapters = withoutChapters + mangaId },
    )
}

private suspend fun loadVariants(container: DesktopAppContainer, refs: List<MangaRef>): List<MangaVariant> {
    return withContext(Dispatchers.IO) {
        refs.distinct().mapNotNull { ref ->
            val manga = container.mangaRepository.getMangaByUrlAndSourceId(ref.url, ref.sourceId)
                ?: return@mapNotNull null
            val source = container.sourceManager.getOrStub(ref.sourceId)
            MangaVariant(
                mangaId = manga.id,
                ref = ref,
                sourceName = source.name,
                lang = source.lang,
                installed = container.sourceManager.get(ref.sourceId) != null,
            )
        }
    }
}

data class VariantSearchResult(val found: Int, val failedSources: Int)

/** Looks for the same title in the sources not linked yet and links the matches. */
suspend fun findOtherVariants(
    container: DesktopAppContainer,
    title: String,
    known: List<MangaVariant>,
): VariantSearchResult = withContext(Dispatchers.IO) {
    val knownSources = known.map { it.ref.sourceId }.toSet() + LocalSource.ID
    val remaining = container.sourceManager.getAll()
        .filterIsInstance<CatalogueSource>()
        .filterNot { it.id in knownSources }
    val semaphore = Semaphore(4)

    val matches = coroutineScope {
        remaining.map { source ->
            async {
                semaphore.withPermit {
                    runCatching {
                        val page = source.getSearchManga(1, title, source.getFilterList())
                        val match = page.mangas.firstOrNull { titleKey(it.title) == titleKey(title) }
                        match?.let { saveNetworkManga(container, source.id, it) }
                    }.onFailure { if (it is CancellationException) throw it }
                }
            }
        }.awaitAll()
    }

    val found = matches.mapNotNull { it.getOrNull() }
    MangaVariantLinks(container.preferenceStore)
        .link(known.map { it.ref } + found.map { MangaRef(it.source, it.url) })
    VariantSearchResult(found = found.size, failedSources = matches.count { it.isFailure })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageBar(
    selection: VariantSelection,
    shownMangaId: Long,
    onSelect: (MangaVariant) -> Unit,
    isSearching: Boolean,
    onSearchOtherLanguages: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        selection.variants.forEach { variant ->
            FilterChip(
                selected = variant.mangaId == shownMangaId,
                enabled = variant.installed,
                onClick = { onSelect(variant) },
                label = { Text("${languageDisplayName(variant.lang)} · ${variant.sourceName}") },
            )
        }
        TextButton(onClick = onSearchOtherLanguages, enabled = !isSearching) {
            if (isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Text(if (isSearching) " Procurando..." else " Procurar outros idiomas")
        }
    }
}
