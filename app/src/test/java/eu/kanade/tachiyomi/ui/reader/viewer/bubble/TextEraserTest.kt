package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class TextEraserTest {

    private val text = PixelArea(left = 30, top = 30, right = 70, bottom = 70)

    @Test
    fun `erases text and keeps the outline`() {
        val image = TestImage(WHITE)
        image.drawOutline(BLACK)
        image.fill(PixelArea(45, 40, 50, 60), BLACK)

        val shown = image.erase()

        shown.count { it != WHITE } shouldBe image.outlineSize
    }

    @Test
    fun `erases small marks that stick out of the text`() {
        val image = TestImage(WHITE)
        image.drawOutline(BLACK)
        image.fill(PixelArea(70, 40, 77, 44), BLACK)

        val shown = image.erase()

        shown.count { it != WHITE } shouldBe image.outlineSize
    }

    @Test
    fun `keeps an outline close around the text`() {
        val image = TestImage(WHITE)
        image.drawOutline(BLACK)
        val closeText = PixelArea(left = 16, top = 16, right = 84, bottom = 84)
        image.fill(PixelArea(45, 40, 50, 60), BLACK)

        val shown = image.erase(closeText)

        shown.count { it != WHITE } shouldBe image.outlineSize
    }

    @Test
    fun `erases the middle of text that touches the outline`() {
        val image = TestImage(WHITE)
        image.drawOutline(BLACK)
        image.fill(PixelArea(10, 50, 60, 52), BLACK)

        val shown = image.erase()

        shown[image.position(50, 50)] shouldBe WHITE
        shown[image.position(20, 50)] shouldBe BLACK
        shown[image.position(10, 20)] shouldBe BLACK
    }

    @Test
    fun `erases white text with the colour of a black bubble`() {
        val image = TestImage(BLACK)
        image.drawOutline(WHITE)
        image.fill(PixelArea(45, 40, 50, 60), WHITE)

        val shown = image.erase()

        shown.count { it != BLACK } shouldBe image.outlineSize
        eraseText(image.pixels, SIZE, text).bubbleColor shouldBe BLACK
    }

    private fun TestImage.erase(text: PixelArea = this@TextEraserTest.text): List<Int> {
        val cover = eraseText(pixels, SIZE, text).pixels
        return pixels.mapIndexed { index, color -> if (cover[index] == 0) color else cover[index] }
    }

    private class TestImage(background: Int) {
        val pixels = IntArray(SIZE * SIZE) { background }
        var outlineSize = 0
            private set

        fun position(x: Int, y: Int) = y * SIZE + x

        fun fill(area: PixelArea, color: Int) {
            for (y in area.top..<area.bottom) for (x in area.left..<area.right) pixels[position(x, y)] = color
        }

        fun drawOutline(color: Int) {
            fill(PixelArea(10, 10, 90, 12), color)
            fill(PixelArea(10, 88, 90, 90), color)
            fill(PixelArea(10, 10, 12, 90), color)
            fill(PixelArea(88, 10, 90, 90), color)
            outlineSize = pixels.count { it == color }
        }
    }
}

private const val SIZE = 100
private const val WHITE = -0x1
private const val BLACK = -0x1000000
