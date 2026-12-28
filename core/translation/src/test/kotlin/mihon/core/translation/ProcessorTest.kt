package mihon.core.translation

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ProcessorTest {

    @Test
    fun `slow cores are left out`() {
        // Four fast cores of two kinds, like in a Snapdragon 778G
        fastCoreCount(listOf(300, 300, 300, 300, 980, 980, 980, 1024), coreCount = 8) shouldBe 4
        // Two fast cores, like in many cheaper phones
        fastCoreCount(listOf(320, 320, 320, 320, 320, 320, 1024, 1024), coreCount = 8) shouldBe 2
    }

    @Test
    fun `a single fast core gets help`() {
        fastCoreCount(listOf(300, 300, 300, 1024), coreCount = 4) shouldBe 2
    }

    @Test
    fun `devices with equal cores don't use all of them`() {
        fastCoreCount(emptyList(), coreCount = 8) shouldBe 4
        fastCoreCount(List(8) { 1024 }, coreCount = 8) shouldBe 4
        fastCoreCount(emptyList(), coreCount = 2) shouldBe 2
    }
}
