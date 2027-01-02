package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.random.Random

class EnglishMatchingTest {

    @Test
    fun `finds how far the same page is moved`() {
        val page = randomPage(seed = 1)
        val moved = FloatArray(page.size) { index ->
            val x = index % PageThumbnail.WIDTH + 2
            val y = index / PageThumbnail.WIDTH - 1
            if (x < PageThumbnail.WIDTH && y >= 0) page[y * PageThumbnail.WIDTH + x] else 255f
        }

        val alignment = PageThumbnail(page).align(PageThumbnail(moved))

        alignment.score shouldBeGreaterThan 0.9f
        alignment.scale shouldBe 1f
        alignment.moveX shouldBe 2f / PageThumbnail.WIDTH
        alignment.moveY shouldBe -1f / PageThumbnail.HEIGHT
    }

    @Test
    fun `tells different and blank pages apart`() {
        val page = PageThumbnail(randomPage(seed = 1))
        val blank = PageThumbnail(FloatArray(PageThumbnail.WIDTH * PageThumbnail.HEIGHT) { 255f })

        page.align(PageThumbnail(randomPage(seed = 2))).score shouldBeLessThan 0.5f
        page.align(blank).score shouldBe 0f
    }

    @Test
    fun `pairs areas by place and leaves out those without a partner`() {
        val areas = listOf(
            PixelArea(0, 0, 100, 100),
            PixelArea(200, 0, 300, 100),
            PixelArea(500, 500, 600, 600),
        )
        val others = listOf(
            PixelArea(215, 10, 315, 110),
            PixelArea(15, 10, 115, 110),
            PixelArea(800, 800, 900, 900),
        )

        pairAreas(areas, others).toSet() shouldBe setOf(0 to 1, 1 to 0)
    }

    private fun randomPage(seed: Int): FloatArray {
        val random = Random(seed)
        return FloatArray(PageThumbnail.WIDTH * PageThumbnail.HEIGHT) { random.nextInt(256).toFloat() }
    }
}
