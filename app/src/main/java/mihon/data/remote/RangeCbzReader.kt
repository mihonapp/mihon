package mihon.data.remote

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * Pure-Kotlin HTTP `Range` CBZ streamer (blueprint §3.2): fetches only the tail (~64 KB) of a
 * remote `.cbz` to parse the ZIP End-of-Central-Directory (EOCD) and Central Directory (CD), then
 * streams individual pages on demand without downloading the full archive first.
 *
 * Zero Android framework imports so this compiles and tests on plain JVM.
 */
class RangeCbzReader private constructor(
    val segments: List<String>,
    val fileSize: Long,
    val pages: List<PageEntry>,
) {

    data class PageEntry(
        val name: String,
        val compressionMethod: Int,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
        val extraLenHint: Int,
    )

    sealed interface OpenResult {
        data class Ready(val reader: RangeCbzReader) : OpenResult
        data class FallbackFull(val bytes: ByteArray) : OpenResult
        data object Unsupported : OpenResult
        data object NotFound : OpenResult
    }

    /** Streams a single page by index using a single HTTP `Range` request. */
    fun readPage(storage: RemoteStorage, pageIndex: Int): Result<ByteArray> = runCatching {
        val entry = pages.getOrNull(pageIndex)
            ?: throw IOException("Page index $pageIndex out of bounds (${pages.size})")
        if (entry.uncompressedSize > MAX_PAGE_BYTES || entry.compressedSize > MAX_PAGE_BYTES) {
            throw IOException(
                "Page ${entry.name} exceeds size limit (uncompressed=${entry.uncompressedSize}, compressed=${entry.compressedSize})",
            )
        }
        if (entry.compressedSize == 0L) {
            return@runCatching when (entry.compressionMethod) {
                METHOD_STORED -> ByteArray(0)
                else -> throw IOException("Empty compressed stream for ${entry.name}")
            }
        }

        val start = entry.localHeaderOffset
        val nameLen = entry.name.toByteArray(Charsets.UTF_8).size.toLong()
        val estLen = 30L + nameLen + entry.extraLenHint + entry.compressedSize + LFH_EXTRA_SLACK
        val endInclusive = minOf(start + estLen - 1L, fileSize - 1L)

        val raw = when (val res = storage.getRange(segments, start, endInclusive, MAX_PAGE_BYTES + 65536L).getOrThrow()) {
            is RangeResult.Partial -> res.bytes
            is RangeResult.Full -> {
                if (start > Int.MAX_VALUE || endInclusive + 1L > Int.MAX_VALUE) {
                    throw IOException("Full fallback offset overflow")
                }
                val s = start.toInt()
                val e = minOf((endInclusive + 1L).toInt(), res.bytes.size)
                if (s > e) throw IOException("Full fallback slice out of bounds")
                res.bytes.copyOfRange(s, e)
            }
            RangeResult.Unsupported -> throw IOException("Server does not support Range requests")
        }

        if (raw.size < 30 || readU32Le(raw, 0) != SIG_LFH) {
            throw IOException("Invalid ZIP local file header for ${entry.name}")
        }
        val lfhNameLen = readU16Le(raw, 26)
        val lfhExtraLen = readU16Le(raw, 28)
        val dataOffset = 30 + lfhNameLen + lfhExtraLen
        val compLen = entry.compressedSize.toInt()

        val compressed = if (dataOffset + compLen <= raw.size) {
            raw.copyOfRange(dataOffset, dataOffset + compLen)
        } else {
            val exactStart = start + dataOffset
            val exactEnd = exactStart + entry.compressedSize - 1L
            when (val retry = storage.getRange(segments, exactStart, exactEnd, MAX_PAGE_BYTES + 65536L).getOrThrow()) {
                is RangeResult.Partial -> retry.bytes
                else -> throw IOException("Unexpected non-partial response on exact payload range")
            }
        }

        if (compressed.size != compLen) {
            throw IOException("Truncated page ${entry.name}: got ${compressed.size} of $compLen bytes")
        }

        when (entry.compressionMethod) {
            METHOD_STORED -> compressed
            METHOD_DEFLATE -> inflateRaw(compressed, entry.name)
            else -> throw IOException("Unsupported ZIP compression method ${entry.compressionMethod}")
        }
    }

    companion object {
        private const val INITIAL_TAIL_BYTES = 64L * 1024L
        private const val MAX_CD_BYTES = 8L * 1024L * 1024L
        private const val MAX_PAGE_BYTES = 200L * 1024L * 1024L
        private const val LFH_EXTRA_SLACK = 1024L

        private const val SIG_EOCD = 0x06054b50L
        private const val SIG_CD = 0x02014b50L
        private const val SIG_LFH = 0x04034b50L

        private const val METHOD_STORED = 0
        private const val METHOD_DEFLATE = 8

        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "jxl")

        fun open(storage: RemoteStorage, segments: List<String>): Result<OpenResult> = runCatching {
            val fileSize = storage.sizeOf(segments) ?: return@runCatching OpenResult.NotFound
            if (fileSize < 22L) {
                throw IOException("Remote CBZ is too small ($fileSize bytes)")
            }

            val tailLen = minOf(fileSize, INITIAL_TAIL_BYTES)
            val tailStart = fileSize - tailLen
            val tailEnd = fileSize - 1L

            val tailBytes = when (val res = storage.getRange(segments, tailStart, tailEnd).getOrThrow()) {
                is RangeResult.Partial -> res.bytes
                is RangeResult.Full -> return@runCatching OpenResult.FallbackFull(res.bytes)
                RangeResult.Unsupported -> return@runCatching OpenResult.Unsupported
            }

            val eocd = parseEocd(tailBytes)
            if (eocd.cdSize == 0xFFFFFFFFL || eocd.cdOffset == 0xFFFFFFFFL || eocd.entryCount == 0xFFFF) {
                throw IOException("ZIP64 archives are not supported for Range streaming")
            }
            val cdEndExcl = eocd.cdOffset + eocd.cdSize
            if (eocd.cdSize > MAX_CD_BYTES || cdEndExcl > fileSize) {
                throw IOException("Invalid ZIP Central Directory bounds")
            }

            val cdBytes = if (eocd.cdSize == 0L) {
                ByteArray(0)
            } else if (eocd.cdOffset >= tailStart && cdEndExcl <= fileSize && tailBytes.size.toLong() == tailLen) {
                val relStart = (eocd.cdOffset - tailStart).toInt()
                val relEnd = (cdEndExcl - tailStart).toInt()
                tailBytes.copyOfRange(relStart, relEnd)
            } else {
                when (val res = storage.getRange(segments, eocd.cdOffset, cdEndExcl - 1L, MAX_CD_BYTES).getOrThrow()) {
                    is RangeResult.Partial -> res.bytes
                    is RangeResult.Full -> return@runCatching OpenResult.FallbackFull(res.bytes)
                    RangeResult.Unsupported -> return@runCatching OpenResult.Unsupported
                }
            }

            val pages = parseCentralDirectory(cdBytes, eocd.entryCount)
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }

            OpenResult.Ready(RangeCbzReader(segments, fileSize, pages))
        }

        private data class Eocd(val entryCount: Int, val cdSize: Long, val cdOffset: Long)

        private fun parseEocd(tail: ByteArray): Eocd {
            if (tail.size < 22) throw IOException("Tail buffer too small for EOCD")
            for (pos in (tail.size - 22) downTo 0) {
                if (readU32Le(tail, pos) == SIG_EOCD) {
                    val commentLen = readU16Le(tail, pos + 20)
                    if (pos + 22 + commentLen == tail.size) {
                        return Eocd(
                            entryCount = readU16Le(tail, pos + 10),
                            cdSize = readU32Le(tail, pos + 12),
                            cdOffset = readU32Le(tail, pos + 16),
                        )
                    }
                }
            }
            throw IOException("ZIP End-of-Central-Directory not found")
        }

        private fun parseCentralDirectory(cd: ByteArray, expected: Int): List<PageEntry> {
            val out = mutableListOf<PageEntry>()
            var pos = 0
            var count = 0
            while (pos < cd.size && count < expected) {
                if (pos + 46 > cd.size || readU32Le(cd, pos) != SIG_CD) {
                    throw IOException("Bad ZIP Central Directory header at offset $pos")
                }
                val method = readU16Le(cd, pos + 10)
                val compSize = readU32Le(cd, pos + 20)
                val uncompSize = readU32Le(cd, pos + 24)
                val nameLen = readU16Le(cd, pos + 28)
                val extraLen = readU16Le(cd, pos + 30)
                val commentLen = readU16Le(cd, pos + 32)
                val localOffset = readU32Le(cd, pos + 42)
                if (compSize == 0xFFFFFFFFL || uncompSize == 0xFFFFFFFFL || localOffset == 0xFFFFFFFFL) {
                    throw IOException("ZIP64 per-entry sentinel is not supported for Range streaming")
                }

                val nameStart = pos + 46
                val nameEnd = nameStart + nameLen
                if (nameEnd > cd.size) throw IOException("Truncated ZIP entry name")
                val name = String(cd, nameStart, nameLen, Charsets.UTF_8)

                if (!name.endsWith("/") && isImage(name)) {
                    out += PageEntry(
                        name = name,
                        compressionMethod = method,
                        compressedSize = compSize,
                        uncompressedSize = uncompSize,
                        localHeaderOffset = localOffset,
                        extraLenHint = extraLen,
                    )
                }

                pos = nameEnd + extraLen + commentLen
                count++
            }
            return out
        }

        private fun inflateRaw(compressed: ByteArray, name: String): ByteArray {
            val inflater = Inflater(true)
            try {
                inflater.setInput(compressed)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, n)
                        if (out.size().toLong() > MAX_PAGE_BYTES) {
                            throw IOException("Inflated page $name exceeded size limit")
                        }
                    }
                }
                return out.toByteArray()
            } finally {
                inflater.end()
            }
        }

        private fun isImage(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext in IMAGE_EXTS
        }

        private fun readU16Le(buf: ByteArray, offset: Int): Int =
            ByteBuffer.wrap(buf, offset, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF

        private fun readU32Le(buf: ByteArray, offset: Int): Long =
            ByteBuffer.wrap(buf, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

        /** Natural (human) page ordering matching `tm-archive::natural_cmp`. */
        internal fun naturalCompare(a: String, b: String): Int {
            var i = 0
            var j = 0
            while (i < a.length && j < b.length) {
                val ca = a[i]
                val cb = b[j]
                if (ca.isDigit() && cb.isDigit()) {
                    var ei = i
                    while (ei < a.length && a[ei].isDigit()) ei++
                    var ej = j
                    while (ej < b.length && b[ej].isDigit()) ej++
                    val na = a.substring(i, ei).trimStart('0').ifEmpty { "0" }
                    val nb = b.substring(j, ej).trimStart('0').ifEmpty { "0" }
                    val cmp = na.length.compareTo(nb.length).let { if (it != 0) it else na.compareTo(nb) }
                    if (cmp != 0) return cmp
                    i = ei
                    j = ej
                } else {
                    val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                    if (cmp != 0) return cmp
                    i++
                    j++
                }
            }
            return (a.length - i).compareTo(b.length - j)
        }
    }
}
