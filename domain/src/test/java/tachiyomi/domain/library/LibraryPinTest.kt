package tachiyomi.domain.library

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.manga.model.MangaUpdate
import kotlin.random.Random

@Execution(ExecutionMode.CONCURRENT)
class LibraryPinTest {

    @Test
    fun `removing a title from the library clears its pin`() {
        val update = removeFromLibraryUpdate(1)

        update.favoriteAt shouldBe null
        update.pinned shouldBe false
        update.isSet(MangaUpdate::favoriteAt) shouldBe true
        update.isSet(MangaUpdate::pinned) shouldBe true
    }

    @Test
    fun `pins the selection when any entry is unpinned`() {
        shouldPinLibrarySelection(listOf(true, false, true)) shouldBe true
    }

    @Test
    fun `unpins the selection only when every entry is pinned`() {
        shouldPinLibrarySelection(listOf(true, true)) shouldBe false
    }

    @Test
    fun `keeps pinned entries ahead of the current sort`() {
        data class Item(val title: String, val pinned: Boolean)

        val items = listOf(
            Item("B", pinned = false),
            Item("A", pinned = true),
            Item("C", pinned = false),
            Item("D", pinned = true),
        )

        val sorted = items.sortedPinnedFirst(
            isPinned = { it.pinned },
            comparator = compareBy { it.title },
        )

        sorted.map { it.title } shouldBe listOf("A", "D", "B", "C")
    }

    @Test
    fun `keeps pinned entries ahead after a descending sort`() {
        data class Item(val title: String, val pinned: Boolean)

        val items = listOf(
            Item("A", pinned = false),
            Item("C", pinned = true),
            Item("B", pinned = false),
            Item("D", pinned = true),
        )

        val sorted = items.sortedPinnedFirst(
            isPinned = { it.pinned },
            comparator = compareByDescending { it.title },
        )

        sorted.map { it.title } shouldBe listOf("D", "C", "B", "A")
    }

    @Test
    fun `keeps pinned entries ahead when both groups are shuffled`() {
        data class Item(val title: String, val pinned: Boolean)

        val items = listOf(
            Item("A", pinned = true),
            Item("B", pinned = false),
            Item("C", pinned = true),
            Item("D", pinned = false),
            Item("E", pinned = true),
        )

        val shuffled = items.shuffledPinnedFirst(
            isPinned = { it.pinned },
            seed = 7,
        )

        shuffled.take(3).all { it.pinned } shouldBe true
        shuffled.drop(3).none { it.pinned } shouldBe true
        shuffled.filter { it.pinned }.map { it.title }.toSet() shouldBe setOf("A", "C", "E")
        shuffled.filterNot { it.pinned }.map { it.title }.toSet() shouldBe setOf("B", "D")
    }

    @Test
    fun `reproduces the same shuffled arrangement for the same seed`() {
        data class Item(val title: String, val pinned: Boolean)

        val items = listOf(
            Item("A", pinned = true),
            Item("B", pinned = false),
            Item("C", pinned = true),
            Item("D", pinned = false),
            Item("E", pinned = true),
            Item("F", pinned = false),
        )

        val first = items.shuffledPinnedFirst(isPinned = { it.pinned }, seed = 11)
        val second = items.shuffledPinnedFirst(isPinned = { it.pinned }, seed = 11)

        first.map { it.title } shouldBe second.map { it.title }
    }

    @Test
    fun `shuffles unpinned entries when nothing is pinned`() {
        data class Item(val title: String, val pinned: Boolean)

        val items = listOf(
            Item("A", pinned = false),
            Item("B", pinned = false),
            Item("C", pinned = false),
            Item("D", pinned = false),
        )

        val shuffled = items.shuffledPinnedFirst(isPinned = { it.pinned }, seed = 3)

        shuffled.none { it.pinned } shouldBe true
        shuffled.map { it.title }.toSet() shouldBe setOf("A", "B", "C", "D")
        shuffled.map { it.title } shouldBe
            items.shuffledPinnedFirst(isPinned = { it.pinned }, seed = 3).map { it.title }
    }

    @Test
    fun `shuffles pinned entries when everything is pinned`() {
        data class Item(val title: String, val pinned: Boolean)

        val items = listOf(
            Item("A", pinned = true),
            Item("B", pinned = true),
            Item("C", pinned = true),
            Item("D", pinned = true),
        )

        val shuffled = items.shuffledPinnedFirst(isPinned = { it.pinned }, seed = 5)

        shuffled.all { it.pinned } shouldBe true
        shuffled.map { it.title }.toSet() shouldBe setOf("A", "B", "C", "D")
        shuffled.map { it.title } shouldBe
            items.shuffledPinnedFirst(isPinned = { it.pinned }, seed = 5).map { it.title }
    }

    @Test
    fun `shuffles each group with the same seed`() {
        data class Item(val title: String, val pinned: Boolean)

        val items = listOf(
            Item("A", pinned = false),
            Item("B", pinned = true),
            Item("C", pinned = false),
            Item("D", pinned = true),
            Item("E", pinned = false),
            Item("F", pinned = true),
        )
        val seed = 19
        val random = Random(seed)

        val shuffled = items.shuffledPinnedFirst(isPinned = { it.pinned }, seed = seed)

        shuffled.map { it.title } shouldBe (
            items.filter { it.pinned }.shuffled(random) + items.filterNot { it.pinned }.shuffled(random)
            ).map { it.title }
    }
}
