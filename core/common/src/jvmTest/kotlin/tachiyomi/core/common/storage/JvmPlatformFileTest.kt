package tachiyomi.core.common.storage

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toOkioPath
import okio.buffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class JvmPlatformFileTest {

    @Test
    fun `supports directory and file creation, IO, listing, find, rename, delete`(@TempDir tempDir: File) {
        val root = JvmPlatformFile(tempDir.toOkioPath())
        root.exists() shouldBe true
        root.isDirectory shouldBe true
        root.isFile shouldBe false

        val subDir = root.createDirectory("chapters").shouldNotBeNull()
        subDir.exists() shouldBe true
        subDir.isDirectory shouldBe true
        subDir.name shouldBe "chapters"

        val page = subDir.createFile("001.txt").shouldNotBeNull()
        page.exists() shouldBe true
        page.isFile shouldBe true
        page.name shouldBe "001.txt"

        page.openSink().buffer().use { sink ->
            sink.writeUtf8("hello mihon")
        }
        page.openSource().buffer().use { source ->
            source.readUtf8()
        } shouldBe "hello mihon"

        subDir.createFile("002.txt").shouldNotBeNull()
        subDir.listFiles().mapNotNull { it.name } shouldContainExactlyInAnyOrder listOf("001.txt", "002.txt")

        val found = subDir.findFile("001.txt").shouldNotBeNull()
        found.name shouldBe "001.txt"
        subDir.findFile("missing.txt").shouldBeNull()

        page.renameTo("001_renamed.txt") shouldBe true
        page.name shouldBe "001_renamed.txt"
        page.exists() shouldBe true
        subDir.findFile("001.txt").shouldBeNull()
        subDir.findFile("001_renamed.txt").shouldNotBeNull()

        page.delete() shouldBe true
        page.exists() shouldBe false
    }

    @Test
    fun `exists returns false after external deletion`(@TempDir tempDir: File) {
        val externalFile = File(tempDir, "external.dat").apply { writeText("data") }
        val platformFile = JvmPlatformFile(externalFile.toOkioPath())

        platformFile.exists() shouldBe true
        externalFile.delete() shouldBe true
        platformFile.exists() shouldBe false
    }

    @Test
    fun `factory resolves file URI`(@TempDir tempDir: File) {
        val externalFile = File(tempDir, "sample.txt").apply { writeText("uri content") }
        val factory = JvmPlatformFileFactory()

        val resolved = factory.fromUri(externalFile.toURI().toString()).shouldNotBeNull()
        resolved.exists() shouldBe true
        resolved.name shouldBe "sample.txt"
        resolved.openSource().buffer().use { it.readUtf8() } shouldBe "uri content"
    }
}
