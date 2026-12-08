package mihon.desktop.ui.language

import io.kotest.matchers.shouldBe
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.JvmPreferenceStore
import java.io.File
import java.util.Locale

class LanguagePriorityTest {

    @Test
    fun `starts with the computer language followed by English`() {
        defaultLanguagePriority(Locale.forLanguageTag("pt-BR")) shouldBe listOf("pt-BR", "en")
        defaultLanguagePriority(Locale.forLanguageTag("es-AR")) shouldBe listOf("es", "en")
        defaultLanguagePriority(Locale.forLanguageTag("en-US")) shouldBe listOf("en")
    }

    @Test
    fun `orders by preference and keeps the original order for the rest`() {
        val langs = listOf("ja", "EN", "fr", "pt-BR", "en")

        langs.sortedByLanguage(listOf("pt-BR", "en")) { it } shouldBe listOf("pt-BR", "EN", "en", "ja", "fr")
    }

    @Test
    fun `keeps the saved order after restarting`(@TempDir directory: File) {
        val file = File(directory, "prefs.json").toOkioPath()

        languagePriorityPreference(JvmPreferenceStore(file)).set(listOf("ja", "pt-BR"))

        languagePriorityPreference(JvmPreferenceStore(file)).get() shouldBe listOf("ja", "pt-BR")
    }

    @Test
    fun `names languages in Portuguese`() {
        languageDisplayName("ja") shouldBe "Japonês"
        languageDisplayName("all") shouldBe "Multilíngue"
        languageDisplayName("") shouldBe "Outros"
    }
}
