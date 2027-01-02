package eu.kanade.tachiyomi.data.coil

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class BorderCropTest {

    private fun luma(width: Int, height: Int, value: (x: Int, y: Int) -> Int): IntArray {
        return IntArray(width * height) { index -> value(index % width, index / width) }
    }

    @Test
    fun `cuts white borders`() {
        val image = luma(20, 20) { x, y -> if (x in 4 until 16 && y in 4 until 16) 0 else 255 }

        BorderCrop.find(image, 20, 20) shouldBe BorderCrop.Bounds(4, 4, 16, 16)
    }

    @Test
    fun `cuts black borders`() {
        val image = luma(20, 20) { x, y -> if (x in 4 until 16 && y in 4 until 16) 255 else 0 }

        BorderCrop.find(image, 20, 20) shouldBe BorderCrop.Bounds(4, 4, 16, 16)
    }

    @Test
    fun `leaves an image without borders whole`() {
        val image = IntArray(20 * 20) { 255 }

        BorderCrop.find(image, 20, 20) shouldBe null
    }

    @Test
    fun `leaves mixed borders whole`() {
        val image = luma(20, 20) { x, y ->
            val border = x < 2 || y < 2 || x >= 18 || y >= 18
            if (border && (x / 2 + y / 2) % 2 == 0) 0 else 255
        }

        BorderCrop.find(image, 20, 20) shouldBe null
    }
}
