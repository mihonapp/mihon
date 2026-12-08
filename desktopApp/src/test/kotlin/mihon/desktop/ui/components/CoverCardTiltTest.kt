package mihon.desktop.ui.components

import androidx.compose.ui.geometry.Offset
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CoverCardTiltTest {

    @Test
    fun `resting state shows 3-4 Japanese manga angle with right spine and top pages`() {
        val tilt = calculateBookTilt(
            hovered = false,
            pointerX = 100f,
            pointerY = 150f,
            width = 200f,
            height = 300f,
        )
        val box = projectBookBox(
            center = Offset(100f, 150f),
            bookWidth = 140f,
            bookHeight = 210f,
            bookDepth = 26f,
            yawDeg = tilt.yawDeg,
            pitchDeg = tilt.pitchDeg,
        )

        tilt.yawDeg shouldBeLessThan 0f
        tilt.pitchDeg shouldBeGreaterThan 0f
        box.showRightSpine.shouldBeTrue()
        box.showLeftPages.shouldBeFalse()
        box.showTopPages.shouldBeTrue()
        box.backTopRight.x shouldBeGreaterThan box.frontTopRight.x
        box.backTopLeft.y shouldBeLessThan box.frontTopLeft.y
    }

    @Test
    fun `hovering far right rotates book to reveal left page fore-edge`() {
        val tilt = calculateBookTilt(
            hovered = true,
            pointerX = 200f,
            pointerY = 150f,
            width = 200f,
            height = 300f,
        )
        val box = projectBookBox(
            center = Offset(100f, 150f),
            bookWidth = 140f,
            bookHeight = 210f,
            bookDepth = 26f,
            yawDeg = tilt.yawDeg,
            pitchDeg = tilt.pitchDeg,
        )

        tilt.yawDeg shouldBeGreaterThan 0f
        box.showRightSpine.shouldBeFalse()
        box.showLeftPages.shouldBeTrue()
        box.backTopLeft.x shouldBeLessThan box.frontTopLeft.x
    }

    @Test
    fun `zero dimensions fall back safely to resting state`() {
        val tilt = calculateBookTilt(
            hovered = true,
            pointerX = 10f,
            pointerY = 10f,
            width = 0f,
            height = 0f,
        )

        tilt.yawDeg shouldBe -22f
        tilt.pitchDeg shouldBe 8f
    }
}
