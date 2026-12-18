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
}
