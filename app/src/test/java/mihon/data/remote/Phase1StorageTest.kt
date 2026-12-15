package mihon.data.remote

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Layer 3 Fault-Injection & Chaos Tests for Phase 1 on Mihon (pure JVM, zero Android runtime):
 * - HTTP Range CBZ streaming opens Chapter 1 without issuing a full GET
 * - Server rejecting Range falls back cleanly to full archive bytes
 * - Mid-stream disconnect fails cleanly without corrupting state
 * - DualEndpointStorage LAN -> Tailscale failover updates EndpointMode (LAN 10 -> REMOTE 2)
 */
class Phase1StorageTest {

    private class FakeRangeStorage(
        override val protocolName: String = "FakeWebDAV",
    ) : RemoteStorage {
        val files = mutableMapOf<String, ByteArray>()
        val rejectRange = AtomicBoolean(false)
        val offline = AtomicBoolean(false)
        val dropAfterBytes = AtomicLong(0L)
        val delayMs = AtomicLong(0L)
        val rangeGets = AtomicInteger(0)
        val fullGets = AtomicInteger(0)

        fun putBytes(segments: List<String>, data: ByteArray) {
            files[segments.joinToString("/")] = data
        }

        private fun checkHealth() {
            val d = delayMs.get()
            if (d > 0L) Thread.sleep(d)
            if (offline.get()) throw IOException("Simulated offline NAS")
        }

        override fun testConnection(): Result<Unit> = runCatching { checkHealth() }

        override fun probe(timeoutMs: Long): Boolean {
            if (offline.get()) return false
            val d = delayMs.get()
            if (d > timeoutMs) {
                Thread.sleep(timeoutMs)
                return false
            }
            if (d > 0L) Thread.sleep(d)
            return true
        }

        override fun sizeOf(segments: List<String>): Long? {
            if (offline.get()) return null
            return files[segments.joinToString("/")]?.size?.toLong()
        }

        override fun list(segments: List<String>): List<RemoteEntry>? = emptyList()

        override fun put(segments: List<String>, length: Long, openStream: () -> InputStream): Result<Unit> =
            runCatching {
                checkHealth()
                files[segments.joinToString("/")] = openStream().use { it.readBytes() }
            }

        override fun get(
            segments: List<String>,
            target: File,
            onProgress: (bytesRead: Long, total: Long) -> Unit,
        ): Result<Unit> = runCatching {
            checkHealth()
            val data = files[segments.joinToString("/")] ?: throw IOException("404")
            fullGets.incrementAndGet()
            target.writeBytes(data)
            onProgress(data.size.toLong(), data.size.toLong())
        }

        override fun getRange(
            segments: List<String>,
            start: Long,
            endInclusive: Long,
            maxBytes: Long,
        ): Result<RangeResult> = runCatching {
            checkHealth()
            val data = files[segments.joinToString("/")] ?: throw IOException("404")
            if (rejectRange.get()) {
                fullGets.incrementAndGet()
                return@runCatching RangeResult.Full(data)
            }
            val s = start.toInt()
            val e = minOf(endInclusive.toInt(), data.size - 1)
            val slice = data.copyOfRange(s, e + 1)
            rangeGets.incrementAndGet()
            val drop = dropAfterBytes.get().toInt()
            if (drop in 1 until slice.size) {
                throw IOException("Simulated mid-stream disconnect after $drop bytes")
            }
            RangeResult.Partial(slice)
        }

        override fun delete(segments: List<String>): Result<Unit> = runCatching {
            files.remove(segments.joinToString("/"))
        }

        override fun move(from: List<String>, to: List<String>): Result<Unit> = runCatching {
            val d = files.remove(from.joinToString("/")) ?: return@runCatching
            files[to.joinToString("/")] = d
        }
    }

    private fun packCbz(pages: List<Pair<String, ByteArray>>, deflated: Boolean = false): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, bytes) in pages) {
                val entry = ZipEntry(name)
                if (!deflated) {
                    entry.method = ZipEntry.STORED
                    entry.size = bytes.size.toLong()
                    entry.compressedSize = bytes.size.toLong()
                    val crc = CRC32().apply { update(bytes) }.value
                    entry.crc = crc
                } else {
                    entry.method = ZipEntry.DEFLATED
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `range stream opens chapter 1 and reads pages without full download`() {
        val p1 = ByteArray(40 * 1024) { 0x11 }
        val p2 = ByteArray(40 * 1024) { 0x22 }
        val p10 = ByteArray(40 * 1024) { 0x33 }
        val cbz = packCbz(listOf("10.jpg" to p10, "1.jpg" to p1, "2.jpg" to p2))

        val storage = FakeRangeStorage()
        val segs = listOf("MangaDex (EN)", "Dandadan", "Ch 1.cbz")
        storage.putBytes(segs, cbz)

        val open = RangeCbzReader.open(storage, segs).getOrThrow()
        assertTrue(open is RangeCbzReader.OpenResult.Ready)
        val reader = (open as RangeCbzReader.OpenResult.Ready).reader

        assertEquals(listOf("1.jpg", "2.jpg", "10.jpg"), reader.pages.map { it.name })
        assertArrayEquals(p1, reader.readPage(storage, 0).getOrThrow())
        assertArrayEquals(p2, reader.readPage(storage, 1).getOrThrow())
        assertEquals(0, storage.fullGets.get())
        assertTrue(storage.rangeGets.get() >= 3)
    }

    @Test
    fun `range stream supports deflated CBZ entries`() {
        val p1 = "deflated-manga-page-content-".repeat(200).toByteArray()
        val cbz = packCbz(listOf("01.png" to p1), deflated = true)

        val storage = FakeRangeStorage()
        val segs = listOf("MangaDex (EN)", "DeflatedSeries", "Ch 1.cbz")
        storage.putBytes(segs, cbz)

        val reader = (RangeCbzReader.open(storage, segs).getOrThrow() as RangeCbzReader.OpenResult.Ready).reader
        assertArrayEquals(p1, reader.readPage(storage, 0).getOrThrow())
        assertEquals(0, storage.fullGets.get())
    }

    @Test
    fun `range rejected falls back cleanly to full archive bytes`() {
        val cbz = packCbz(listOf("1.jpg" to "fallback-page".toByteArray()))
        val storage = FakeRangeStorage().apply { rejectRange.set(true) }
        val segs = listOf("MangaDex (EN)", "Sakamoto", "Ch 1.cbz")
        storage.putBytes(segs, cbz)

        val open = RangeCbzReader.open(storage, segs).getOrThrow()
        assertTrue(open is RangeCbzReader.OpenResult.FallbackFull)
        assertArrayEquals(cbz, (open as RangeCbzReader.OpenResult.FallbackFull).bytes)
        assertEquals(0, storage.rangeGets.get())
        assertEquals(1, storage.fullGets.get())
    }

    @Test
    fun `nas disconnect mid-stream returns failure cleanly`() {
        val cbz = packCbz(listOf("1.jpg" to ByteArray(32 * 1024) { 0x55 }))
        val storage = FakeRangeStorage()
        val segs = listOf("MangaDex (EN)", "Kagurabachi", "Ch 1.cbz")
        storage.putBytes(segs, cbz)

        val reader = (RangeCbzReader.open(storage, segs).getOrThrow() as RangeCbzReader.OpenResult.Ready).reader
        storage.dropAfterBytes.set(16L)
        assertTrue(reader.readPage(storage, 0).isFailure)
    }

    @Test
    fun `dual endpoint fails over from LAN to Remote within timeout and adjusts prefetch depth`() {
        val lan = FakeRangeStorage("LAN").apply { delayMs.set(1500L) }
        val tailscale = FakeRangeStorage("Tailscale")
        val cbz = packCbz(listOf("1.jpg" to "via-tailscale".toByteArray()))
        val segs = listOf("MangaDex (EN)", "Frieren", "Ch 1.cbz")
        tailscale.putBytes(segs, cbz)

        val dual = DualEndpointStorage(primary = lan, fallback = tailscale, lanProbeTimeoutMs = 250L)
        val start = System.currentTimeMillis()
        val open = RangeCbzReader.open(dual, segs).getOrThrow()
        val elapsed = System.currentTimeMillis() - start

        assertTrue(open is RangeCbzReader.OpenResult.Ready)
        assertEquals(EndpointMode.REMOTE, dual.activeMode)
        assertEquals(2, dual.activeMode.prefetchAhead)
        assertTrue(elapsed < 1200L, "Failover took too long: ${elapsed}ms")
        val bytes = (open as RangeCbzReader.OpenResult.Ready).reader.readPage(dual, 0).getOrThrow()
        assertArrayEquals("via-tailscale".toByteArray(), bytes)
    }
}
