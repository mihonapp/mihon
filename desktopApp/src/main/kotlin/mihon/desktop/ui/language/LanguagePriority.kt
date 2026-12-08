package mihon.desktop.ui.language

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.util.Locale

private val UI_LOCALE = Locale.forLanguageTag("pt-BR")

/** Source language codes that Brazilian readers are likely to look for, offered even before any source has them. */
val COMMON_LANGUAGES = listOf("pt-BR", "en", "es", "es-419", "fr", "it", "de", "ja", "ko", "zh", "ru", "id")

fun defaultLanguagePriority(locale: Locale): List<String> {
    val isBrazilian = locale.language == "pt" && locale.country == "BR"
    val computerLanguage = if (isBrazilian) "pt-BR" else locale.language
    return listOf(computerLanguage, "en").distinct()
}

fun languagePriorityPreference(preferenceStore: PreferenceStore): Preference<List<String>> {
    return preferenceStore.getObjectFromString(
        key = "desktop_language_priority",
        defaultValue = defaultLanguagePriority(Locale.getDefault()),
        serializer = { languages -> languages.joinToString(",") },
        deserializer = { saved -> saved.split(",").filter { it.isNotBlank() } },
    )
}

/** Stable: languages outside [priority] keep their order, after the preferred ones. */
fun <T> List<T>.sortedByLanguage(priority: List<String>, languageOf: (T) -> String): List<T> {
    return sortedBy { item ->
        val language = languageOf(item)
        val rank = priority.indexOfFirst { it.equals(language, ignoreCase = true) }
        if (rank >= 0) rank else priority.size
    }
}

fun languageDisplayName(code: String): String {
    return when (code) {
        "all" -> "Multilíngue"
        "", "other" -> "Outros"
        else -> Locale.forLanguageTag(code)
            .getDisplayName(UI_LOCALE)
            .ifBlank { code }
            .replaceFirstChar { it.titlecase(UI_LOCALE) }
    }
}
