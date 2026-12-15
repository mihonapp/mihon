package mihon.data.lansync

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import mihon.data.remote.RemoteEntry
import mihon.data.remote.RemoteStorage
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Base64

/**
 * Layer 1 (Shared Golden Vectors) & Layer 2 (Async NAS-Relay) tests for `relay-storage/1`.
 * Vectors match `docs/protocol/vectors/relay-storage-1/` in `mehdiacho/TachiMana` byte-for-byte.
 */
class RelayStorageTest {

    private class InMemoryRemoteStorage : RemoteStorage {
        override val protocolName: String = "InMemory"
        val files = mutableMapOf<String, ByteArray>()

        override fun testConnection(): Result<Unit> = Result.success(Unit)
        override fun sizeOf(segments: List<String>): Long? = files[segments.joinToString("/")]?.size?.toLong()

        override fun list(segments: List<String>): List<RemoteEntry> {
            val prefix = if (segments.isEmpty()) "" else segments.joinToString("/") + "/"
            return files.entries
                .filter { it.key.startsWith(prefix) && !it.key.removePrefix(prefix).contains('/') }
                .map { RemoteEntry(it.key.removePrefix(prefix), isDirectory = false, size = it.value.size.toLong()) }
        }

        override fun put(segments: List<String>, length: Long, openStream: () -> InputStream): Result<Unit> =
            runCatching {
                files[segments.joinToString("/")] = openStream().use { it.readBytes() }
            }

        override fun get(
            segments: List<String>,
            target: File,
            onProgress: (bytesRead: Long, total: Long) -> Unit,
        ): Result<Unit> = runCatching {
            val bytes = files[segments.joinToString("/")] ?: throw IOException("404")
            target.writeBytes(bytes)
            onProgress(bytes.size.toLong(), bytes.size.toLong())
        }

        override fun delete(segments: List<String>): Result<Unit> = runCatching {
            files.remove(segments.joinToString("/"))
        }

        override fun move(from: List<String>, to: List<String>): Result<Unit> = runCatching {
            val bytes = files.remove(from.joinToString("/")) ?: return@runCatching
            files[to.joinToString("/")] = bytes
        }
    }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun `golden vector 01 matches Rust TMS1 envelope byte-for-byte`() {
        val linkKey = "test-link-key-0123456789abcdef"
        val profileId = "prof-main"
        val deviceId = "phone-pixel"
        val nonce = hexToBytes("000102030405060708090a0b")
        val plaintext = """{"version":1,"profileId":"prof-main","deviceId":"phone-pixel","fromSeq":1,"toSeq":1,"writtenAt":1700000000000,"entries":[]}"""
        val expectedKeyHex = "293270bf6d78304a587395e58c9bffdcd9a75167fe06dc865e2d7aecfd5b1097"
        val expectedEnvelopeB64 = "VE1TMQABAgMEBQYHCAkKC+fotwKJCElmHPibZqtg4f0CVlNyZnrp6NP3yk/KZ6RF43x758eyppVKiNpTJU5n7C/N8IvMBfA1AWpGgJ7huHmyH68PQyznVYgrraul/Xq1GiYj00IL+35NEFC9mC7ahnka+s0y+lzurKq4BDYHTBvvrA8KHubXVNOTK/Wg/s9NGd0y94aVoOs/HX0="

        assertEquals("seg-000000000001-000000000001.enc", RelayCrypto.segmentFilename(1L, 1L))
        assertEquals(1L to 1L, RelayCrypto.parseSegmentFilename("seg-000000000001-000000000001.enc"))
        assertEquals(expectedKeyHex, bytesToHex(RelayCrypto.deriveKey(linkKey)))

        val sealed = RelayCrypto.sealBytesWithNonce(
            linkKey = linkKey,
            profileId = profileId,
            deviceId = deviceId,
            nonce = nonce,
            plaintext = plaintext.toByteArray(Charsets.UTF_8),
        )
        assertEquals(expectedEnvelopeB64, Base64.getEncoder().encodeToString(sealed))

        val unsealed = RelayCrypto.unsealBytes(linkKey, profileId, deviceId, sealed).getOrThrow()
        assertArrayEquals(plaintext.toByteArray(Charsets.UTF_8), unsealed)
    }

    @Test
    fun `golden vector 02 rejects wrong key, wrong AAD, or tampered ciphertext`() {
        val env = Base64.getDecoder().decode(
            "VE1TMQABAgMEBQYHCAkKC+fotwKJCElmHPibZqtg4f0CVlNyZnrp6NP3yk/KZ6RF43x758eyppVKiNpTJU5n7C/N8IvMBfA1AWpGgJ7huHmyH68PQyznVYgrraul/Xq1GiYj00IL+35NEFC9mC7ahnka+s0y+lzurKq4BDYHTBvvrA8KHubXVNOTK/Wg/s9NGd0y94aVoOs/HX0=",
        )
        assertTrue(RelayCrypto.unsealBytes("wrong-link-key-0123456789abcdef", "prof-main", "phone-pixel", env).isFailure)
        assertTrue(RelayCrypto.unsealBytes("test-link-key-0123456789abcdef", "prof-other", "phone-pixel", env).isFailure)
        assertTrue(RelayCrypto.unsealBytes("test-link-key-0123456789abcdef", "prof-main", "pc-desktop", env).isFailure)

        val tampered = env.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0x01).toByte() }
        assertTrue(RelayCrypto.unsealBytes("test-link-key-0123456789abcdef", "prof-main", "phone-pixel", tampered).isFailure)
    }

    @Test
    fun `offline peers exchange encrypted segments through NAS relay`(@TempDir tempDir: File) {
        val nas = InMemoryRemoteStorage()
        val carrier = RelayCarrier(nas)
        val linkKey = "shared-link-key-42"

        val entries = listOf(
            RelayEntry(
                changeId = "c-1",
                deviceId = "pc-desktop",
                at = 1700000001000L,
                seq = 1L,
                kind = "chapter.read",
                target = buildJsonObject {
                    put("sourceId", JsonPrimitive(100))
                    put("mangaUrl", JsonPrimitive("/m/1"))
                    put("chapterUrl", JsonPrimitive("/c/1"))
                },
                value = buildJsonObject {
                    put("read", JsonPrimitive(true))
                    put("lastPageRead", JsonPrimitive(22))
                },
            ),
        )

        val pushedSeq = carrier.pushSegment("prof-main", "pc-desktop", linkKey, entries, writtenAt = 1700000002000L).getOrThrow()
        assertEquals(1L, pushedSeq)

        val pulled = carrier.pullFromPeer("prof-main", "pc-desktop", linkKey, cursor = 0L, tempDir = tempDir).getOrThrow()
        assertEquals(1, pulled.segmentsRead)
        assertEquals(1L, pulled.newCursor)
        assertEquals(entries, pulled.entries)

        // Pulling again at cursor = 1 returns zero new segments.
        val second = carrier.pullFromPeer("prof-main", "pc-desktop", linkKey, cursor = pulled.newCursor, tempDir = tempDir).getOrThrow()
        assertEquals(0, second.segmentsRead)
        assertTrue(second.entries.isEmpty())
    }
}
