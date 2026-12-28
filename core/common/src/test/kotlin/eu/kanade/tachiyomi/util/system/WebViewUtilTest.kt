package eu.kanade.tachiyomi.util.system

import androidx.webkit.UserAgentMetadata
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class WebViewUtilTest {

    // As Chrome 158 and WebView 157 send them
    @Test
    fun `brands follow the claimed version`() {
        chromeBrandVersions(158, "158.0.8127.42") shouldBe listOf(
            Triple("Chromium", "158", "158.0.8127.42"),
            Triple("Not.A/Brand", "24", "24.0.0.0"),
            Triple("Google Chrome", "158", "158.0.8127.42"),
        )
        chromeBrandVersions(157, "157.0.8103.50").map { it.first } shouldBe
            listOf("Not-A.Brand", "Google Chrome", "Chromium")
    }

    @Test
    fun `a phone user agent keeps the hints of the device`() {
        val hints = deviceHints("Linux; Android 10; K", "Mobile Safari/537.36")
        hints.platform shouldBe "Android"
        hints.platformVersion shouldBe "16.0.0"
        hints.model shouldBe "Pixel 9"
        hints.architecture shouldBe ""
        hints.bitness shouldBe UserAgentMetadata.BITNESS_DEFAULT
        hints.isMobile shouldBe true
    }

    @Test
    fun `a tablet user agent isn't mobile`() {
        val hints = deviceHints("Linux; Android 10; K", "Safari/537.36")
        hints.platform shouldBe "Android"
        hints.model shouldBe "Pixel 9"
        hints.isMobile shouldBe false
    }

    @Test
    fun `a desktop user agent drops the hints of the device`() {
        val windows = deviceHints("Windows NT 10.0; Win64; x64", "Safari/537.36")
        windows.platform shouldBe "Windows"
        windows.platformVersion shouldBe "19.0.0"
        windows.model shouldBe ""
        windows.architecture shouldBe "x86"
        windows.bitness shouldBe 64
        windows.isMobile shouldBe false

        val mac = deviceHints("Macintosh; Intel Mac OS X 10_15_7", "Safari/537.36")
        mac.platform shouldBe "macOS"
        mac.architecture shouldBe "arm"
        mac.model shouldBe ""

        val linux = deviceHints("X11; Linux x86_64", "Safari/537.36")
        linux.platform shouldBe "Linux"
        linux.platformVersion shouldBe ""
        linux.architecture shouldBe "x86"
    }

    private fun deviceHints(system: String, suffix: String): UserAgentMetadata {
        val userAgent = "Mozilla/5.0 ($system) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 $suffix"
        return UserAgentMetadata.Builder()
            .setPlatform("Android")
            .setPlatformVersion("16.0.0")
            .setModel("Pixel 9")
            .setArchitecture("")
            .setMobile(true)
            .setDevice(userAgent)
            .build()
    }
}
