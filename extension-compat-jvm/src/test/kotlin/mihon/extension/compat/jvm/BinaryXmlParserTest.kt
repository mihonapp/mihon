package mihon.extension.compat.jvm

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BinaryXmlParserTest {

    @Test
    fun `parses UTF-8 binary AXML AndroidManifest and extracts Mihon extension metadata`() {
        val axml = buildTestManifestAxml(utf8 = true)

        val metadata = ApkManifestReader.parseManifestXml(axml)

        metadata.pkgName shouldBe "eu.kanade.tachiyomi.extension.en.test"
        metadata.versionCode shouldBe 5L
        metadata.versionName shouldBe "1.4.5"
        metadata.label shouldBe "Tachiyomi: Test"
        metadata.sourceClassNames shouldContainExactly listOf(
            "eu.kanade.tachiyomi.extension.en.test.TestSource",
        )
        metadata.isNsfw shouldBe true
        metadata.libVersion shouldBe 1.4
    }

    @Test
    fun `parses UTF-16 binary AXML AndroidManifest from APK archive`(@TempDir tempDir: File) {
        val apkFile = File(tempDir, "test-ext.apk")
        val axml = buildTestManifestAxml(utf8 = false)
        ZipOutputStream(apkFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(axml)
            zos.closeEntry()
        }

        val metadata = ApkManifestReader.readFromApk(apkFile)

        metadata.pkgName shouldBe "eu.kanade.tachiyomi.extension.en.test"
        metadata.versionCode shouldBe 5L
        metadata.versionName shouldBe "1.4.5"
        metadata.label shouldBe "Tachiyomi: Test"
        metadata.sourceClassNames shouldContainExactly listOf(
            "eu.kanade.tachiyomi.extension.en.test.TestSource",
        )
        metadata.isNsfw shouldBe true
        metadata.libVersion shouldBe 1.4
    }

    private fun buildTestManifestAxml(utf8: Boolean): ByteArray {
        val pool = mutableListOf<String>()
        fun strIdx(value: String): Int {
            val existing = pool.indexOf(value)
            if (existing >= 0) return existing
            pool.add(value)
            return pool.lastIndex
        }

        // Pre-register all strings
        val sManifest = strIdx("manifest")
        val sPackage = strIdx("package")
        val sPkgVal = strIdx("eu.kanade.tachiyomi.extension.en.test")
        val sVersionCode = strIdx("versionCode")
        val sVersionName = strIdx("versionName")
        val sVersionNameVal = strIdx("1.4.5")
        val sApplication = strIdx("application")
        val sLabel = strIdx("label")
        val sLabelVal = strIdx("Tachiyomi: Test")
        val sMetaData = strIdx("meta-data")
        val sName = strIdx("name")
        val sValue = strIdx("value")
        val sExtClassKey = strIdx("tachiyomi.extension.class")
        val sExtClassVal = strIdx(".TestSource")
        val sExtNsfwKey = strIdx("tachiyomi.extension.nsfw")

        val bodyChunks = ByteArrayOutputStream()
        bodyChunks.write(buildStringPoolChunk(pool, utf8))

        // <manifest package="..." versionCode="5" versionName="1.4.5">
        bodyChunks.write(
            buildStartElementChunk(
                nameIdx = sManifest,
                attributes = listOf(
                    AxmlAttr(nameIdx = sPackage, rawValueIdx = sPkgVal, dataType = 0x03, data = sPkgVal),
                    AxmlAttr(nameIdx = sVersionCode, rawValueIdx = -1, dataType = 0x10, data = 5),
                    AxmlAttr(
                        nameIdx = sVersionName,
                        rawValueIdx = sVersionNameVal,
                        dataType = 0x03,
                        data = sVersionNameVal,
                    ),
                ),
            ),
        )

        // <application label="Tachiyomi: Test">
        bodyChunks.write(
            buildStartElementChunk(
                nameIdx = sApplication,
                attributes = listOf(
                    AxmlAttr(nameIdx = sLabel, rawValueIdx = sLabelVal, dataType = 0x03, data = sLabelVal),
                ),
            ),
        )

        // <meta-data android:name="tachiyomi.extension.class" android:value=".TestSource" />
        bodyChunks.write(
            buildStartElementChunk(
                nameIdx = sMetaData,
                attributes = listOf(
                    AxmlAttr(nameIdx = sName, rawValueIdx = sExtClassKey, dataType = 0x03, data = sExtClassKey),
                    AxmlAttr(nameIdx = sValue, rawValueIdx = sExtClassVal, dataType = 0x03, data = sExtClassVal),
                ),
            ),
        )
        bodyChunks.write(buildEndElementChunk(sMetaData))

        // <meta-data android:name="tachiyomi.extension.nsfw" android:value="1" />
        bodyChunks.write(
            buildStartElementChunk(
                nameIdx = sMetaData,
                attributes = listOf(
                    AxmlAttr(nameIdx = sName, rawValueIdx = sExtNsfwKey, dataType = 0x03, data = sExtNsfwKey),
                    AxmlAttr(nameIdx = sValue, rawValueIdx = -1, dataType = 0x10, data = 1),
                ),
            ),
        )
        bodyChunks.write(buildEndElementChunk(sMetaData))

        bodyChunks.write(buildEndElementChunk(sApplication))
        bodyChunks.write(buildEndElementChunk(sManifest))

        val bodyBytes = bodyChunks.toByteArray()
        val totalSize = 8 + bodyBytes.size
        val root = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        root.putShort(0x0003) // RES_XML_TYPE
        root.putShort(8)
        root.putInt(totalSize)
        root.put(bodyBytes)
        return root.array()
    }

    private data class AxmlAttr(
        val nameIdx: Int,
        val rawValueIdx: Int,
        val dataType: Int,
        val data: Int,
    )

    private fun buildStringPoolChunk(strings: List<String>, utf8: Boolean): ByteArray {
        val offsets = IntArray(strings.size)
        val stringData = ByteArrayOutputStream()
        strings.forEachIndexed { index, str ->
            offsets[index] = stringData.size()
            if (utf8) {
                val utf8Bytes = str.toByteArray(StandardCharsets.UTF_8)
                stringData.write(str.length and 0x7F)
                stringData.write(utf8Bytes.size and 0x7F)
                stringData.write(utf8Bytes)
                stringData.write(0)
            } else {
                val utf16Bytes = str.toByteArray(StandardCharsets.UTF_16LE)
                stringData.write(str.length and 0xFF)
                stringData.write((str.length ushr 8) and 0xFF)
                stringData.write(utf16Bytes)
                stringData.write(0)
                stringData.write(0)
            }
        }
        while (stringData.size() % 4 != 0) {
            stringData.write(0)
        }

        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val dataBytes = stringData.toByteArray()
        val chunkSize = stringsStart + dataBytes.size

        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0001) // RES_STRING_POOL_TYPE
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(if (utf8) 1 shl 8 else 0)
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        offsets.forEach { buf.putInt(it) }
        buf.put(dataBytes)
        return buf.array()
    }

    private fun buildStartElementChunk(nameIdx: Int, attributes: List<AxmlAttr>): ByteArray {
        val headerSize = 16
        val payloadPrefixSize = 20
        val attrSize = 20
        val chunkSize = headerSize + payloadPrefixSize + attributes.size * attrSize

        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0102) // RES_XML_START_ELEMENT_TYPE
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(1) // lineNumber
        buf.putInt(-1) // comment

        buf.putInt(-1) // ns
        buf.putInt(nameIdx)
        buf.putShort(payloadPrefixSize.toShort()) // attributeStart
        buf.putShort(attrSize.toShort()) // attributeSize
        buf.putShort(attributes.size.toShort()) // attributeCount
        buf.putShort(0) // idIndex
        buf.putShort(0) // classIndex
        buf.putShort(0) // styleIndex

        for (attr in attributes) {
            buf.putInt(-1) // ns
            buf.putInt(attr.nameIdx)
            buf.putInt(attr.rawValueIdx)
            buf.putShort(8) // Res_value.size
            buf.put(0) // res0
            buf.put(attr.dataType.toByte())
            buf.putInt(attr.data)
        }
        return buf.array()
    }

    private fun buildEndElementChunk(nameIdx: Int): ByteArray {
        val chunkSize = 24
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0103) // RES_XML_END_ELEMENT_TYPE
        buf.putShort(16)
        buf.putInt(chunkSize)
        buf.putInt(1) // lineNumber
        buf.putInt(-1) // comment
        buf.putInt(-1) // ns
        buf.putInt(nameIdx)
        return buf.array()
    }
}
