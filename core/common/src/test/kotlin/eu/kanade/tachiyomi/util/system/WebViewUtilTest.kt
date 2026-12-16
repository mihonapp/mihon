package eu.kanade.tachiyomi.util.system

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
    fun `a non-Chrome user agent gets only the GREASE brand`() {
        val firefox = "Mozilla/5.0 (Android 14; Mobile; rv:146.0) Gecko/146.0 Firefox/146.0"
        brandVersionsFor(firefox, "157.0.8103.50") shouldBe
            (listOf(Triple("Not-A.Brand", "99", "99.0.0.0")) to "157.0.8103.50")
    }

    @Test
    fun `a Chrome user agent gets Chrome's brands and the WebView's exact version`() {
        val chrome = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/158.0.0.0 Mobile Safari/537.36"
        brandVersionsFor(chrome, "158.0.8127.42") shouldBe
            (chromeBrandVersions(158, "158.0.8127.42") to "158.0.8127.42")
    }

    @Test
    fun `an unreadable WebView version leaves non-Chrome metadata alone`() {
        brandVersionsFor("Mozilla/5.0 (Android 14; Mobile; rv:146.0) Gecko/146.0 Firefox/146.0", null) shouldBe null
    }
}
