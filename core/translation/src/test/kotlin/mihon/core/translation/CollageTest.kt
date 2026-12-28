package mihon.core.translation

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CollageTest {

    private val page = Box(0, 0, 672, 960)

    @Test
    fun `regions are packed without overlapping`() {
        val regions = listOf(Box(10, 20, 210, 320), Box(400, 100, 600, 380), Box(50, 700, 250, 900))
        val collage = arrangeRegions(regions, page)

        collage.pieces.map { it.source }.toSet() shouldBe regions.toSet()
        collage.width * collage.height shouldBeLessThan 672 * 960 / 2
        collage.width % 32 shouldBe 0
        collage.height % 32 shouldBe 0
        val targets = collage.pieces.map { it.target }
        targets.forEach { it.intersect(Box(0, 0, collage.width, collage.height)) shouldBe it }
        targets.forEach { target -> targets.count { it.intersect(target).area > 0 } shouldBe 1 }
    }

    @Test
    fun `a box is found again on the page`() {
        val regions = listOf(Box(10, 20, 210, 320), Box(400, 100, 600, 380))
        val collage = arrangeRegions(regions, page)

        collage.pieces.forEach { (source, target) ->
            val box = Box(target.left + 5, target.top + 6, target.left + 45, target.top + 106)
            collage.toPage(box) shouldBe Box(source.left + 5, source.top + 6, source.left + 45, source.top + 106)
        }
    }

    @Test
    fun `overlapping regions are joined`() {
        val regions = listOf(Box(0, 0, 200, 200), Box(20, 20, 220, 220))
        arrangeRegions(regions, page).pieces.single().source shouldBe Box(0, 0, 220, 220)
    }

    @Test
    fun `a page full of text is taken as a whole`() {
        val regions = listOf(Box(-20, -20, 660, 500), Box(20, 480, 700, 980))
        val collage = arrangeRegions(regions, page)

        collage.pieces shouldHaveSize 1
        collage.width shouldBe 672
        collage.height shouldBe 960
    }
}
