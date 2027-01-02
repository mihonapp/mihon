package mihon.domain.migration.usecases

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import kotlin.time.Instant

class MigrateMangaUseCaseTest {

    @Test
    fun `migrates read state, bookmarks and fetch dates for volume-only series`() {
        val fetched = Instant.fromEpochMilliseconds(1_000)
        val prev = listOf(
            chapter(id = 1, volume = "1", read = true, bookmark = true, dateFetch = fetched),
            chapter(id = 2, volume = "2", read = true),
            chapter(id = 3, volume = "3", read = false, bookmark = true),
        )
        val target = listOf(
            chapter(id = 11, volume = "1"),
            chapter(id = 12, volume = "2"),
            chapter(id = 13, volume = "3"),
            chapter(id = 14, volume = "4"),
        )

        val updates = migrateChapters(prev, target).associateBy { it.id }

        updates.keys shouldContainExactlyInAnyOrder setOf(11L, 12L, 13L)
        updates[11L]?.read shouldBe true
        updates[11L]?.bookmark shouldBe true
        updates[11L]?.dateFetch shouldBe fetched
        updates[12L]?.read shouldBe true
        updates[13L]?.read shouldBe null
        updates[13L]?.bookmark shouldBe true
    }

    @Test
    fun `migrates read state from volume-only entry to volumed chapters`() {
        val prev = listOf(
            chapter(id = 1, volume = "1", read = true),
            chapter(id = 2, volume = "2", read = false),
        )
        val target = listOf(
            chapter(id = 11, volume = "1", number = "1"),
            chapter(id = 12, volume = "1", number = "5"),
            chapter(id = 13, volume = "2", number = "6"),
        )

        val updates = migrateChapters(prev, target).associateBy { it.id }

        updates[11L]?.read shouldBe true
        updates[12L]?.read shouldBe true
        updates[13L]?.read shouldBe null
    }

    @Test
    fun `does not mark partially read volume as read when migrating to volume-only entry`() {
        val prev = listOf(
            chapter(id = 1, volume = "1", number = "1", read = true),
            chapter(id = 2, volume = "2", number = "2", read = true),
            chapter(id = 3, volume = "2", number = "3", read = false),
        )
        val target = listOf(
            chapter(id = 11, volume = "1"),
            chapter(id = 12, volume = "2"),
            chapter(id = 13, volume = "3"),
        )

        val updates = migrateChapters(prev, target).associateBy { it.id }

        updates[11L]?.read shouldBe true
        updates[12L]?.read shouldBe null
        updates[13L]?.read shouldBe null
    }

    @Test
    fun `migrates whole volumes on mixed targets while skipping extras in numbered volumes`() {
        val prev = listOf(
            chapter(id = 1, volume = "1", number = "1", read = true),
            chapter(id = 2, volume = "2", number = "5", read = true),
            chapter(id = 3, volume = "3", number = "11", read = true),
            chapter(id = 4, volume = "3", number = "12", read = false),
        )
        val target = listOf(
            chapter(id = 11, volume = "1"),
            chapter(id = 12, volume = "2"),
            chapter(id = 13, volume = "3", number = "11"),
            chapter(id = 14, volume = "3"),
            chapter(id = 15, volume = "3", number = "12"),
        )

        val updates = migrateChapters(prev, target).associateBy { it.id }

        updates.keys shouldContainExactlyInAnyOrder setOf(11L, 12L, 13L, 15L)
        updates[11L]?.read shouldBe true
        updates[12L]?.read shouldBe true
        updates[13L]?.read shouldBe true
        updates[15L]?.read shouldBe null
    }

    private fun chapter(
        id: Long,
        volume: String? = null,
        number: String? = null,
        read: Boolean = false,
        bookmark: Boolean = false,
        dateFetch: Instant = Instant.fromEpochMilliseconds(0),
    ) = Chapter.create().copy(
        id = id,
        volume = volume?.let(MangaOrdinal::parse),
        number = number?.let(MangaOrdinal::parse),
        read = read,
        bookmark = bookmark,
        dateFetch = dateFetch,
    )
}
