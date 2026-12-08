package mihon.domain.discover

import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.math.pow

class CoverColorsTest {

    private val red = 0xFFD02020.toInt()
    private val blue = 0xFF2040D0.toInt()
    private val gray = 0xFF808080.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private fun luminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val value = (argb shr shift and 0xFF) / 255.0
            return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    private fun contrast(first: Int, second: Int): Double {
        val (darker, lighter) = listOf(luminance(first), luminance(second)).sorted()
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun hueDegrees(argb: Int): Float {
        return argbToHsv(argb).hue * 360f
    }

    @Test
    fun `picks the most common vivid color and ignores gray and white`() {
        val pixels = IntArray(100) { index ->
            when {
                index < 50 -> white
                index < 70 -> gray
                index < 90 -> blue
                else -> red
            }
        }

        val dominant = dominantVividColor(pixels).shouldNotBeNull()

        hueDegrees(dominant).toInt() shouldBe hueDegrees(blue).toInt()
    }

    @Test
    fun `black and white covers have no color`() {
        dominantVividColor(intArrayOf(white, gray, 0xFF000000.toInt())) shouldBe null
        dominantVividColor(intArrayOf()) shouldBe null
    }

    @Test
    fun `a few stray colored pixels do not tint a black and white cover`() {
        val pixels = IntArray(1000) { if (it < 5) red else gray }

        dominantVividColor(pixels) shouldBe null
    }

    @Test
    fun `text stays readable for every hue in both themes`() {
        for (degrees in 0 until 360 step 5) {
            val source = hsvToArgb(degrees / 360f, 1f, 1f)

            val dark = coverPalette(source, darkTheme = true)
            contrast(dark.tint, white).shouldBeGreaterThanOrEqual(4.5)
            contrast(dark.accent, dark.onAccent).shouldBeGreaterThanOrEqual(4.5)

            val light = coverPalette(source, darkTheme = false)
            contrast(light.tint, 0xFF16161C.toInt()).shouldBeGreaterThanOrEqual(4.5)
            contrast(light.accent, light.onAccent).shouldBeGreaterThanOrEqual(4.5)
        }
    }

    @Test
    fun `tint keeps the hue of the cover`() {
        val palette = coverPalette(blue, darkTheme = true)

        // Rounding to 8-bit channels moves the hue by less than a degree.
        hueDegrees(palette.tint) shouldBe (hueDegrees(blue) plusOrMinus 1f)
    }

    @Test
    fun `converting to hsv and back keeps the color`() {
        for (color in listOf(red, blue, gray, white, 0xFF000000.toInt(), 0xFF20D040.toInt(), 0xFFD020C0.toInt())) {
            val (hue, saturation, value) = argbToHsv(color)
            hsvToArgb(hue, saturation, value) shouldBe color
        }
    }
}
