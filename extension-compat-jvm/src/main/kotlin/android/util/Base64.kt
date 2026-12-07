package android.util

import java.nio.charset.StandardCharsets
import java.util.Base64 as JavaBase64

object Base64 {
    const val DEFAULT: Int = 0
    const val NO_PADDING: Int = 1
    const val NO_WRAP: Int = 2
    const val CRLF: Int = 4
    const val URL_SAFE: Int = 8
    const val NO_CLOSE: Int = 16

    @JvmStatic
    fun decode(str: String, flags: Int): ByteArray {
        return decode(str.toByteArray(StandardCharsets.UTF_8), flags)
    }

    @JvmStatic
    fun decode(input: ByteArray, flags: Int): ByteArray {
        return decode(input, 0, input.size, flags)
    }

    @JvmStatic
    fun decode(input: ByteArray, offset: Int, len: Int, flags: Int): ByteArray {
        val slice = if (offset == 0 && len == input.size) {
            input
        } else {
            input.copyOfRange(offset, offset + len)
        }
        val cleaned = String(slice, StandardCharsets.US_ASCII)
            .filterNot { it.isWhitespace() }
            .toByteArray(StandardCharsets.US_ASCII)
        val decoder = if ((flags and URL_SAFE) != 0) {
            JavaBase64.getUrlDecoder()
        } else {
            JavaBase64.getDecoder()
        }
        return decoder.decode(cleaned)
    }

    @JvmStatic
    fun encode(input: ByteArray, flags: Int): ByteArray {
        return encode(input, 0, input.size, flags)
    }

    @JvmStatic
    fun encode(input: ByteArray, offset: Int, len: Int, flags: Int): ByteArray {
        val slice = if (offset == 0 && len == input.size) {
            input
        } else {
            input.copyOfRange(offset, offset + len)
        }
        val isUrlSafe = (flags and URL_SAFE) != 0
        val noWrap = (flags and NO_WRAP) != 0
        val noPadding = (flags and NO_PADDING) != 0
        val useCrlf = (flags and CRLF) != 0

        var encoder = when {
            isUrlSafe -> JavaBase64.getUrlEncoder()
            noWrap -> JavaBase64.getEncoder()
            else -> {
                val sep = if (useCrlf) {
                    byteArrayOf(
                        '\r'.code.toByte(),
                        '\n'.code.toByte(),
                    )
                } else {
                    byteArrayOf('\n'.code.toByte())
                }
                JavaBase64.getMimeEncoder(76, sep)
            }
        }
        if (noPadding) {
            encoder = encoder.withoutPadding()
        }
        val encoded = encoder.encode(slice)
        if (!noWrap && !isUrlSafe && encoded.isNotEmpty()) {
            val sep = if (useCrlf) {
                "\r\n".toByteArray(
                    StandardCharsets.US_ASCII,
                )
            } else {
                "\n".toByteArray(StandardCharsets.US_ASCII)
            }
            return encoded + sep
        }
        return encoded
    }

    @JvmStatic
    fun encodeToString(input: ByteArray, flags: Int): String {
        return String(encode(input, flags), StandardCharsets.US_ASCII)
    }

    @JvmStatic
    fun encodeToString(input: ByteArray, offset: Int, len: Int, flags: Int): String {
        return String(encode(input, offset, len, flags), StandardCharsets.US_ASCII)
    }
}
