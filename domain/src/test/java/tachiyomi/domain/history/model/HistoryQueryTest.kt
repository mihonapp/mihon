package tachiyomi.domain.history.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Instant

class HistoryQueryTest {

    private val history = historyOf(
        title = "JoJo: Stone Ocean",
        author = "Hirohiko Araki",
        tags = listOf("Shounen", "Slice of Life", "group:crusaders"),
        scanlators = listOf("Some Scans"),
    )

    @Test
    fun `words are searched for in the title`() {
        matches("") shouldBe true
        matches("ocean jojo") shouldBe true
        matches("jojo: stone") shouldBe true
        matches("jojo shounen") shouldBe false
    }

    @Test
    fun `terms are searched for in their field`() {
        matches("tag:shounen") shouldBe true
        matches("TAG:SHOUNEN jojo") shouldBe true
        matches("tag:jojo") shouldBe false
        matches("author:araki") shouldBe true
        matches("artist:araki") shouldBe false
        matches("source:local") shouldBe true
    }

    @Test
    fun `a group is whoever made or translated it`() {
        matches("group:araki") shouldBe true
        matches("group:scans") shouldBe true
        matches("group:crusaders") shouldBe true
        matches("group:shounen") shouldBe false
    }

    @Test
    fun `quotes keep words together`() {
        matches("""tag:"slice of life"""") shouldBe true
        matches("""tag: "of life" ocean""") shouldBe true
        matches("""tag:"life of slice"""") shouldBe false
    }

    @Test
    fun `terms after a minus are left out`() {
        matches("-tag:shounen") shouldBe false
        matches("-tag:romance jojo") shouldBe true
    }

    @Test
    fun `all terms have to match`() {
        matches("tag:shounen, group:araki") shouldBe true
        matches("tag:shounen, group:oda") shouldBe false
    }

    @Test
    fun `a term that is still being typed doesn't hide everything`() {
        matches("tag:") shouldBe true
        matches("jojo tag:\"") shouldBe true
    }

    @Test
    fun `history is sorted in both directions`() {
        val entries = listOf(
            historyOf(title = "b", readAt = 3, totalReadDuration = 5),
            historyOf(title = "A", readAt = 1, totalReadDuration = 9),
            historyOf(title = "c", readAt = 2, totalReadDuration = 7),
        )
        entries.sortedBy(HistorySort.Title, isDescending = false).map { it.title } shouldBe listOf("A", "b", "c")
        entries.sortedBy(HistorySort.LastRead, isDescending = true).map { it.title } shouldBe listOf("b", "c", "A")
        entries.sortedBy(HistorySort.ReadDuration, isDescending = true).map { it.title } shouldBe listOf("A", "c", "b")
    }

    private fun matches(query: String) = HistoryQuery.parse(query).matches(history, sourceName = "Local source")

    private fun historyOf(
        title: String,
        author: String? = null,
        tags: List<String> = emptyList(),
        scanlators: List<String> = emptyList(),
        readAt: Long = 0,
        totalReadDuration: Long = 0,
    ) = HistoryWithRelations(
        id = 1,
        chapterId = 1,
        mangaId = 1,
        title = title,
        chapterNumber = 1.0,
        readAt = Instant.fromEpochSeconds(readAt),
        readDuration = 0,
        coverData = MangaCover(mangaId = 1, sourceId = 0, isMangaFavorite = false, url = null, lastModified = null),
        author = author,
        tags = tags,
        scanlators = scanlators,
        totalReadDuration = totalReadDuration,
    )
}
