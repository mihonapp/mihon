package mihon.domain.discover

import kotlin.math.roundToInt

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
    val buckets = Array(HUE_BUCKETS) { mutableListOf<Int>() }
    for (pixel in pixels) {
        val hsv = argbToHsv(pixel)
        if (hsv.saturation >= MIN_SATURATION && hsv.value >= MIN_BRIGHTNESS) {
            buckets[(hsv.hue * HUE_BUCKETS).toInt() % HUE_BUCKETS].add(pixel)
        }
    }

    val largest = buckets.maxBy { it.size }
    if (largest.isEmpty() || largest.size < pixels.size * MIN_VIVID_SHARE) return null

    val red = largest.sumOf { it.red } / largest.size
    val green = largest.sumOf { it.green } / largest.size
    val blue = largest.sumOf { it.blue } / largest.size
    return argb(red, green, blue)
}

/** Keeps the hue of [source] but fixes saturation and brightness so text on it stays readable. */
fun coverPalette(source: Int, darkTheme: Boolean): CoverPalette {
    val (hue, saturation) = argbToHsv(source)
    return if (darkTheme) {
        CoverPalette(
            tint = hsvToArgb(hue, saturation.coerceAtMost(0.8f), 0.42f),
            accent = hsvToArgb(hue, 0.45f, 1f),
            onAccent = DARK_ON_ACCENT,
        )
    } else {
        CoverPalette(
            tint = hsvToArgb(hue, 0.22f, 0.96f),
            accent = hsvToArgb(hue, 0.85f, 0.45f),
            onAccent = LIGHT_ON_ACCENT,
        )
    }
}

/** [hue], [saturation] and [value] all range from 0 to 1. */
data class Hsv(val hue: Float, val saturation: Float, val value: Float)

fun argbToHsv(color: Int): Hsv {
    val red = color.red / 255f
    val green = color.green / 255f
    val blue = color.blue / 255f
    val max = maxOf(red, green, blue)
    val delta = max - minOf(red, green, blue)

    val saturation = if (max == 0f) 0f else delta / max
    val sixths = when {
        delta == 0f -> 0f
        max == red -> (green - blue) / delta
        max == green -> 2f + (blue - red) / delta
        else -> 4f + (red - green) / delta
    }
    val hue = (sixths / 6f).let { if (it < 0f) it + 1f else it }
    return Hsv(hue, saturation, max)
}

fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
    val sixths = (hue - hue.toInt()) * 6f
    val sector = sixths.toInt()
    val fraction = sixths - sector
    val low = value * (1f - saturation)
    val falling = value * (1f - saturation * fraction)
    val rising = value * (1f - saturation * (1f - fraction))
    val (red, green, blue) = when (sector) {
        0 -> Triple(value, rising, low)
        1 -> Triple(falling, value, low)
        2 -> Triple(low, value, rising)
        3 -> Triple(low, falling, value)
        4 -> Triple(rising, low, value)
        else -> Triple(value, low, falling)
    }
    return argb(red.toChannel(), green.toChannel(), blue.toChannel())
}

private fun Float.toChannel(): Int = (this * 255f).roundToInt()

private fun argb(red: Int, green: Int, blue: Int): Int {
    return (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
}

private val Int.red get() = this shr 16 and 0xFF
private val Int.green get() = this shr 8 and 0xFF
private val Int.blue get() = this and 0xFF
