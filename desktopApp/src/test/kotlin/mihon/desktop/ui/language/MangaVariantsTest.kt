package mihon.desktop.ui.language

import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.JvmPreferenceStore
import java.io.File

class MangaVariantsTest {

    private val priority = listOf("pt-BR", "en")

    private fun hit(sourceId: Long, lang: String, title: String) = SourceHit(
        sourceId = sourceId,
        lang = lang,
        manga = SManga.create().apply {
            this.title = title
            url = "/$sourceId/$title"
        },
    )

    private fun variant(mangaId: Long, lang: String, installed: Boolean = true) = MangaVariant(
        mangaId = mangaId,
        ref = MangaRef(sourceId = mangaId, url = "/$mangaId"),
        sourceName = "Fonte $mangaId",
        lang = lang,
        installed = installed,
    )

    @Test
    fun `groups the same title across sources, preferred language first`() {
        val hits = listOf(
            hit(1, "en", "Spy x Family"),
            hit(2, "en", "Berserk"),
            hit(3, "pt-BR", "SPY×FAMILY"),
            hit(4, "pt-BR", "Spy X Family!"),
        )

        val groups = groupByTitle(hits, priority)

        groups.map { group -> group.entries.map { it.sourceId } } shouldBe listOf(listOf(3L, 4L, 1L), listOf(2L))
    }

    @Test
    fun `keeps titles in other alphabets apart`() {
        val groups = groupByTitle(listOf(hit(1, "ja", "ベルセルク"), hit(2, "ja", "ワンピース")), priority)

        groups.size shouldBe 2
    }

    @Test
    fun `picks the first preferred language that is available`() {
        val variants = listOf(variant(1, "ja"), variant(2, "en"), variant(3, "pt-BR"))

        pickVariant(variants, priority, chosen = null)?.mangaId shouldBe 3
        pickVariant(variants, priority, chosen = null, withoutChapters = setOf(3))?.mangaId shouldBe 2
        pickVariant(listOf(variant(1, "ja"), variant(3, "pt-BR", installed = false)), priority, null)?.mangaId shouldBe
            1
    }

    @Test
    fun `keeps the source the reader picked by hand`() {
        val variants = listOf(variant(1, "ja"), variant(3, "pt-BR"))

        pickVariant(variants, priority, chosen = MangaRef(1, "/1"))?.mangaId shouldBe 1
    }

    @Test
    fun `picks nothing when no source can be used`() {
        pickVariant(listOf(variant(1, "en", installed = false)), priority, chosen = null) shouldBe null
    }

    @Test
    fun `linking joins earlier groups and every member sees all of them`(@TempDir directory: File) {
        val store = JvmPreferenceStore(File(directory, "prefs.json").toOkioPath())
        val first = MangaRef(1, "/a|b")
        val second = MangaRef(2, "/c")
        val third = MangaRef(3, "/d")
        val links = MangaVariantLinks(store)

        links.link(listOf(first, second))
        links.link(listOf(second, third))

        links.group(first) shouldBe setOf(first, second, third)
        links.group(third) shouldBe setOf(first, second, third)
    }
}
