package mihon.desktop.ui.theme

import java.awt.Color

private const val HUE_BUCKETS = 24
private const val MIN_SATURATION = 0.35f
private const val MIN_BRIGHTNESS = 0.25f
private const val MIN_VIVID_SHARE = 0.03f

private const val DARK_ON_ACCENT = 0xFF101014.toInt()
private const val LIGHT_ON_ACCENT = 0xFFFFFFFF.toInt()

/** ARGB colors derived from a cover: [tint] backs the page, [accent] fills the main button. */
data class CoverPalette(val tint: Int, val accent: Int, val onAccent: Int)

/** The most common saturated hue among [pixels], or null for a mostly black and white image. */
fun dominantVividColor(pixels: IntArray): Int? {
    val buckets = Array(HUE_BUCKETS) { mutableListOf<Color>() }
    val hsb = FloatArray(3)
    for (pixel in pixels) {
        val color = Color(pixel)
        Color.RGBtoHSB(color.red, color.green, color.blue, hsb)
        val (hue, saturation, brightness) = hsb
        if (saturation >= MIN_SATURATION && brightness >= MIN_BRIGHTNESS) {
            buckets[(hue * HUE_BUCKETS).toInt() % HUE_BUCKETS].add(color)
        }
    }

    val largest = buckets.maxBy { it.size }
    if (largest.isEmpty() || largest.size < pixels.size * MIN_VIVID_SHARE) return null

    val red = largest.sumOf { it.red } / largest.size
    val green = largest.sumOf { it.green } / largest.size
    val blue = largest.sumOf { it.blue } / largest.size
    return Color(red, green, blue).rgb
}

/** Keeps the hue of [source] but fixes saturation and brightness so text on it stays readable. */
fun coverPalette(source: Int, darkTheme: Boolean): CoverPalette {
    val color = Color(source)
    val (hue, saturation) = Color.RGBtoHSB(color.red, color.green, color.blue, null)
    return if (darkTheme) {
        CoverPalette(
            tint = Color.HSBtoRGB(hue, saturation.coerceAtMost(0.8f), 0.42f),
            accent = Color.HSBtoRGB(hue, 0.45f, 1f),
            onAccent = DARK_ON_ACCENT,
        )
    } else {
        CoverPalette(
            tint = Color.HSBtoRGB(hue, 0.22f, 0.96f),
            accent = Color.HSBtoRGB(hue, 0.85f, 0.45f),
            onAccent = LIGHT_ON_ACCENT,
        )
    }
}
