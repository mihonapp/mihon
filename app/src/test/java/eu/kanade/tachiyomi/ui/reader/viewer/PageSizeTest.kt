package eu.kanade.tachiyomi.ui.reader.viewer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PageSizeTest {

    // A 1,000 × 1,500 page on a 2,560 × 1,600 landscape view fits by height (1,600 px); 75% is 1,200 px.
    @Test
    fun `75 percent of fit shows a landscape page 1200 pixels tall`() {
        val scale = PageSize.scale(2560, 1600, 1000, 1500, 75)
        assertEquals(1200f, 1500 * scale, 0.01f)
    }

    // In portrait the same page fits by width (1,600 / 1,000), keeping the share rather than pixels.
    @Test
    fun `share is kept when rotating to portrait`() {
        val scale = PageSize.scale(1600, 2560, 1000, 1500, 75)
        assertEquals(1200f, 1000 * scale, 0.01f)
    }

    @Test
    fun `values outside 25 to 100 percent are clamped`() {
        assertEquals(
            PageSize.scale(1600, 2560, 1000, 1500, 25),
            PageSize.scale(1600, 2560, 1000, 1500, 5),
        )
        assertEquals(1.6f, PageSize.scale(1600, 2560, 1000, 1500, 150), 0.0001f)
    }

    @Test
    fun `zero means no custom page size`() {
        assertEquals(false, PageSize.isOn(0))
        assertEquals(true, PageSize.isOn(25))
    }
}
