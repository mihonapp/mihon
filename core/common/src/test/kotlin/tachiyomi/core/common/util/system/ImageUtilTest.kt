package tachiyomi.core.common.util.system

import io.kotest.matchers.shouldBe
import okio.Buffer
import org.junit.jupiter.api.Test

class ImageUtilTest {

    @Test
    fun `detects avif brands`() {
        ImageUtil.isAvif(ftyp("ftypavif")) shouldBe true
        ImageUtil.isAvif(ftyp("ftypavis")) shouldBe true
        ImageUtil.isAvif(ftyp("ftypmif1avif")) shouldBe true
    }

    @Test
    fun `rejects other brands and truncated boxes`() {
        ImageUtil.isAvif(ftyp("ftypjpeg")) shouldBe false
        ImageUtil.isAvif(Buffer().writeInt(24).writeUtf8("ftypavis")) shouldBe false
    }

    @Test
    fun `peek leaves the source intact`() {
        val source = ftyp("ftypavif")
        ImageUtil.isAvif(source) shouldBe true
        source.readInt() shouldBe 12
        source.readUtf8() shouldBe "ftypavif"
    }

    private fun ftyp(brands: String): Buffer =
        Buffer().writeInt(4 + brands.length).writeUtf8(brands)
}
