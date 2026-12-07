package mihon.extension.compat.jvm

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

internal data class BinaryXmlElement(
    val name: String,
    val attributes: Map<String, String>,
    val children: MutableList<BinaryXmlElement> = mutableListOf(),
)

/**
 * Pure-Kotlin parser for Android's compiled binary XML (AXML) format used in `AndroidManifest.xml`.
 */
internal object BinaryXmlParser {

    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_TYPE = 0x0003
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE = 0x0103

    private const val UTF8_FLAG = 1 shl 8

    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_STRING = 0x03
    private const val TYPE_FLOAT = 0x04
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12

    fun parse(data: ByteArray): BinaryXmlElement {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.remaining() < 8) {
            throw IllegalArgumentException("AXML data too short: ${data.size} bytes")
        }

        val rootType = buf.short.toInt() and 0xFFFF
        val rootHeaderSize = buf.short.toInt() and 0xFFFF
        val rootChunkSize = buf.int
        if (rootType != RES_XML_TYPE) {
            throw IllegalArgumentException("Not a binary XML file (type=0x${rootType.toString(16)})")
        }

        val endOffset = minOf(rootChunkSize, data.size)
        var offset = rootHeaderSize
        var strings: List<String> = emptyList()
        var rootElement: BinaryXmlElement? = null
        val stack = ArrayDeque<BinaryXmlElement>()

        while (offset + 8 <= endOffset) {
            val chunkType = buf.getShort(offset).toInt() and 0xFFFF
            val headerSize = buf.getShort(offset + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(offset + 4)
            if (chunkSize < 8 || offset + chunkSize > endOffset) {
                break
            }

            when (chunkType) {
                RES_STRING_POOL_TYPE -> {
                    strings = parseStringPool(buf, offset, headerSize, chunkSize)
                }
                RES_XML_RESOURCE_MAP_TYPE -> {
                    // Resource ID map not needed when attribute names are resolved from the string pool.
                }
                RES_XML_START_ELEMENT_TYPE -> {
                    val element = parseStartElement(buf, offset, headerSize, strings)
                    if (stack.isEmpty()) {
                        rootElement = element
                    } else {
                        stack.last().children.add(element)
                    }
                    stack.addLast(element)
                }
                RES_XML_END_ELEMENT_TYPE -> {
                    if (stack.isNotEmpty()) {
                        stack.removeLast()
                    }
                }
            }

            offset += chunkSize
        }

        return rootElement ?: throw IllegalArgumentException("No root element found in binary XML")
    }

    private fun parseStringPool(
        buf: ByteBuffer,
        chunkStart: Int,
        headerSize: Int,
        chunkSize: Int,
    ): List<String> {
        val stringCount = buf.getInt(chunkStart + 8)
        val flags = buf.getInt(chunkStart + 16)
        val stringsStart = buf.getInt(chunkStart + 20)
        val isUtf8 = (flags and UTF8_FLAG) != 0

        val offsetsBase = chunkStart + headerSize
        val dataBase = chunkStart + stringsStart
        val chunkEnd = chunkStart + chunkSize

        return List(stringCount) { index ->
            val relOffset = buf.getInt(offsetsBase + index * 4)
            val strPos = dataBase + relOffset
            if (strPos < 0 || strPos >= chunkEnd) {
                ""
            } else if (isUtf8) {
                readUtf8String(buf, strPos)
            } else {
                readUtf16String(buf, strPos)
            }
        }
    }

    private fun readUtf8String(buf: ByteBuffer, startPos: Int): String {
        var pos = startPos
        // Skip UTF-16 character length (1 or 2 bytes)
        val firstCharLen = buf.get(pos++).toInt() and 0xFF
        if ((firstCharLen and 0x80) != 0) {
            pos++
        }
        // Read UTF-8 byte length (1 or 2 bytes)
        var byteLen = buf.get(pos++).toInt() and 0xFF
        if ((byteLen and 0x80) != 0) {
            byteLen = ((byteLen and 0x7F) shl 8) or (buf.get(pos++).toInt() and 0xFF)
        }
        val bytes = ByteArray(byteLen)
        for (i in 0 until byteLen) {
            bytes[i] = buf.get(pos + i)
        }
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun readUtf16String(buf: ByteBuffer, startPos: Int): String {
        var pos = startPos
        var charLen = buf.getShort(pos).toInt() and 0xFFFF
        pos += 2
        if ((charLen and 0x8000) != 0) {
            val low = buf.getShort(pos).toInt() and 0xFFFF
            pos += 2
            charLen = ((charLen and 0x7FFF) shl 16) or low
        }
        val bytes = ByteArray(charLen * 2)
        for (i in bytes.indices) {
            bytes[i] = buf.get(pos + i)
        }
        return String(bytes, StandardCharsets.UTF_16LE)
    }

    private fun parseStartElement(
        buf: ByteBuffer,
        chunkStart: Int,
        headerSize: Int,
        strings: List<String>,
    ): BinaryXmlElement {
        val payloadStart = chunkStart + headerSize
        val nameIdx = buf.getInt(payloadStart + 4)
        val attributeStart = buf.getShort(payloadStart + 8).toInt() and 0xFFFF
        val attributeSize = buf.getShort(payloadStart + 10).toInt() and 0xFFFF
        val attributeCount = buf.getShort(payloadStart + 12).toInt() and 0xFFFF

        val elementName = strings.getOrElse(nameIdx) { "" }
        val attrs = LinkedHashMap<String, String>(attributeCount)

        for (i in 0 until attributeCount) {
            val attrOffset = payloadStart + attributeStart + i * attributeSize
            val attrNameIdx = buf.getInt(attrOffset + 4)
            val rawValueIdx = buf.getInt(attrOffset + 8)
            val dataType = buf.get(attrOffset + 15).toInt() and 0xFF
            val dataValue = buf.getInt(attrOffset + 16)

            val attrName = strings.getOrElse(attrNameIdx) { continue }
            val attrValue = formatAttributeValue(rawValueIdx, dataType, dataValue, strings)
            attrs[attrName] = attrValue
        }

        return BinaryXmlElement(name = elementName, attributes = attrs)
    }

    private fun formatAttributeValue(
        rawValueIdx: Int,
        dataType: Int,
        dataValue: Int,
        strings: List<String>,
    ): String {
        return when (dataType) {
            TYPE_STRING -> strings.getOrElse(dataValue) {
                if (rawValueIdx >= 0) strings.getOrElse(rawValueIdx) { "" } else ""
            }
            TYPE_INT_DEC -> dataValue.toString()
            TYPE_INT_HEX -> "0x${dataValue.toUInt().toString(16)}"
            TYPE_INT_BOOLEAN -> (dataValue != 0).toString()
            TYPE_FLOAT -> Float.fromBits(dataValue).toString()
            TYPE_REFERENCE -> "@0x${dataValue.toUInt().toString(16)}"
            else -> if (rawValueIdx >=
                0
            ) {
                strings.getOrElse(rawValueIdx) { dataValue.toString() }
            } else {
                dataValue.toString()
            }
        }
    }
}
