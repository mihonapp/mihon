package mihon.domain.discover

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.text.Normalizer

const val DESKTOP_FILTER_HIDE_HENTAI_KEY = "desktop_filter_hide_hentai"
const val DESKTOP_FILTER_HIDE_VIOLENCE_KEY = "desktop_filter_hide_violence"

fun hideHentaiPreference(preferenceStore: PreferenceStore): Preference<Boolean> {
    return preferenceStore.getBoolean(DESKTOP_FILTER_HIDE_HENTAI_KEY, true)
}

fun hideViolencePreference(preferenceStore: PreferenceStore): Preference<Boolean> {
    return preferenceStore.getBoolean(DESKTOP_FILTER_HIDE_VIOLENCE_KEY, false)
}

data class ContentFilterConfig(
    val hideHentai: Boolean = true,
    val hideViolence: Boolean = false,
) {
    val isActive: Boolean
        get() = hideHentai || hideViolence

    fun shouldHideManga(
        title: String,
        genre: String? = null,
        description: String? = null,
    ): Boolean {
        if (!isActive) return false

        val combined = buildString {
            append(title)
            if (!genre.isNullOrBlank()) {
                append(' ')
                append(genre)
            }
            if (!description.isNullOrBlank()) {
                append(' ')
                append(description)
            }
        }
        val normalized = normalizeForMatching(combined)
        if (normalized.isBlank()) return false

        if (hideHentai && HENTAI_REGEX.containsMatchIn(normalized)) {
            return true
        }
        if (hideViolence && VIOLENCE_REGEX.containsMatchIn(normalized)) {
            return true
        }
        return false
    }

    fun shouldHideExtension(isNsfw: Boolean, name: String): Boolean {
        if (!hideHentai) return false
        if (isNsfw) return true
        val normalized = normalizeForMatching(name)
        if (normalized.isBlank()) return false
        return HENTAI_REGEX.containsMatchIn(normalized) ||
            EXTENSION_SUBSTRING_TERMS.any { normalized.contains(it) }
    }

    /**
     * Excludes matching TriState genre filters in a source's [FilterList] when supported by the source.
     * Returns `true` if at least one filter was excluded.
     */
    fun applyToFilterList(filters: FilterList): Boolean {
        if (!isActive) return false
        var applied = false
        for (filter in filters) {
            if (applyToFilter(filter)) {
                applied = true
            }
        }
        return applied
    }

    private fun applyToFilter(filter: Filter<*>): Boolean {
        return when (filter) {
            is Filter.TriState -> {
                val normalized = normalizeForMatching(filter.name)
                val shouldExclude = (hideHentai && HENTAI_REGEX.containsMatchIn(normalized)) ||
                    (hideViolence && VIOLENCE_REGEX.containsMatchIn(normalized))
                if (shouldExclude) {
                    filter.state = Filter.TriState.STATE_EXCLUDE
                    true
                } else {
                    false
                }
            }

            is Filter.Group<*> -> {
                var groupApplied = false
                for (child in filter.state) {
                    if (child is Filter<*> && applyToFilter(child)) {
                        groupApplied = true
                    }
                }
                groupApplied
            }

            else -> false
        }
    }

    companion object {
        private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
        private val EXTENSION_SUBSTRING_TERMS = listOf("hentai", "eroge", "porn", "nsfw", "doujinshi", "ecchi")

        private val HENTAI_TERMS = listOf(
            "hentai",
            "ecchi",
            "eroge",
            "harem",
            "suggestive",
            "sugestivo",
            "sexual",
            "sexual content",
            "conteudo sexual",
            "sexual violence",
            "violencia sexual",
            "pornographic",
            "pornografico",
            "erotica",
            "erotico",
            "smut",
            "nsfw",
            "r18",
            "r-18",
            "18+",
            "+18",
            "doujinshi",
            "uncensored",
            "adult",
            "adulto",
            "incest",
            "incesto",
            "netorare",
            "ntr",
            "milf",
            "oppai",
            "ahegao",
            "lewd",
            "lascivious",
            "lolicon",
            "shotacon",
            "futanari",
            "succubus",
        )

        private val VIOLENCE_TERMS = listOf(
            "gore",
            "splatter",
            "extreme violence",
            "violencia extrema",
            "torture",
            "tortura",
            "mutilation",
            "mutilacao",
            "massacre",
            "guro",
            "brutal",
            "violence",
            "violencia",
        )

        private val HENTAI_REGEX = buildTokenRegex(HENTAI_TERMS)
        private val VIOLENCE_REGEX = buildTokenRegex(VIOLENCE_TERMS)

        private fun buildTokenRegex(terms: List<String>): Regex {
            val alternation = terms.joinToString("|") { Regex.escape(it) }
            // Use Unicode letter/digit lookarounds instead of \b so tokens with '+' or '-' (e.g. 18+, +18, r-18) match.
            return Regex("(?<![\\p{L}\\p{N}])(?:$alternation)(?![\\p{L}\\p{N}])")
        }

        private fun normalizeForMatching(input: String): String {
            if (input.isBlank()) return ""
            val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
            return COMBINING_MARKS_REGEX.replace(decomposed, "").lowercase()
        }
    }
}
