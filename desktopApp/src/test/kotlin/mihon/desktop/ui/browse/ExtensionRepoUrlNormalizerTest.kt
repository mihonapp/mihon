package mihon.desktop.ui.browse

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ExtensionRepoUrlNormalizerTest {

    @Test
    fun `converts GitHub blob URL to raw githubusercontent URL`() {
        val input = "https://github.com/keiyoushi/extensions/blob/repo/index.min.json"
        normalizeExtensionRepoUrl(input) shouldBe
            "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json"
    }

    @Test
    fun `converts GitHub raw URL and strips query parameters`() {
        val input = "  https://github.com/keiyoushi/extensions/raw/repo/index.min.json?raw=true  "
        normalizeExtensionRepoUrl(input) shouldBe
            "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json"
    }

    @Test
    fun `leaves direct raw URLs untouched`() {
        val input = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json"
        normalizeExtensionRepoUrl(input) shouldBe input
    }
}
