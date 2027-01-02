package eu.kanade.presentation.browse.components

import androidx.compose.runtime.Composable
import eu.kanade.presentation.library.components.LanguageBadge
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.CollectionsBookmark
import tachiyomi.domain.source.model.legacyLangOf
import tachiyomi.presentation.core.components.Badge

@Composable
internal fun InLibraryBadge(enabled: Boolean) {
    if (enabled) {
        Badge(
            imageVector = MaterialSymbols.Rounded.CollectionsBookmark,
        )
    }
}

@Composable
internal fun OtherLanguageBadge(language: String?, expected: String?) {
    if (language == null || expected == null || language.equals(expected, ignoreCase = true)) return
    LanguageBadge(isLocal = false, language = legacyLangOf(language))
}
