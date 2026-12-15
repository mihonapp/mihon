package mihon.data.lansync

import mihon.data.lansync.DownloadRouter.NetworkState
import mihon.data.lansync.DownloadRouter.RoutingConfig
import mihon.data.lansync.DownloadRouter.RoutingContext
import mihon.data.lansync.DownloadRouter.RoutingPreset
import mihon.data.remote.RemoteEntry
import mihon.data.remote.RemoteStorage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Layer 1 Golden Routing Vector Tests for `queue/2` (mirroring all 8 cases of
 * `docs/protocol/vectors/queue-2/routing-rules.json` in `mehdiacho/TachiMana`) + NAS Pending
 * Outbox + WoL magic packet verification.
 */
class DownloadRouterTest {

    private data class VectorCase(
        val id: String,
        val preset: RoutingPreset,
        val ctx: RoutingContext,
        val expectAction: String,
    )

    @Test
    fun `all 8 queue-2 golden routing vectors match Rust tm-router`() {
        val cases = listOf(
            VectorCase(
                "01-offload-first-lan-worker-online",
                RoutingPreset.OFFLOAD_FIRST,
                RoutingContext(1, 1, NetworkState.LAN, 85, 31.0f, null, false, true),
                "workerToNas",
            ),
            VectorCase(
                "02-balanced-small-batch-stays-local",
                RoutingPreset.BALANCED,
                RoutingContext(5, 1, NetworkState.LAN, 70, 32.0f, null, false, true),
                "local",
            ),
            VectorCase(
                "03-balanced-large-batch-offloads-to-worker",
                RoutingPreset.BALANCED,
                RoutingContext(25, 1, NetworkState.LAN, 70, 32.0f, null, false, true),
                "workerToNas",
            ),
            VectorCase(
                "04-thermal-gate-blocks-local-when-hot-and-worker-offline",
                RoutingPreset.BALANCED,
                RoutingContext(5, 1, NetworkState.LAN, 60, 41.5f, null, false, false),
                "blockWithPrompt",
            ),
            VectorCase(
                "05-low-battery-under-20-blocks-local-when-worker-offline",
                RoutingPreset.BALANCED,
                RoutingContext(3, 1, NetworkState.LAN, 18, 30.0f, 0.0f, false, false),
                "blockWithPrompt",
            ),
            VectorCase(
                "06-battery-20-to-30-allowed-when-charging-wattage-zero-fallback",
                RoutingPreset.BALANCED,
                RoutingContext(3, 1, NetworkState.LAN, 25, 32.0f, 0.0f, true, false),
                "local",
            ),
            VectorCase(
                "07-offload-first-worker-offline-waits-on-nas",
                RoutingPreset.OFFLOAD_FIRST,
                RoutingContext(50, 2, NetworkState.TAILSCALE, 80, 30.0f, null, false, false),
                "waitForWorkerOnNas",
            ),
            VectorCase(
                "08-always-local-overrides-worker",
                RoutingPreset.ALWAYS_LOCAL,
                RoutingContext(100, 5, NetworkState.LAN, 50, 33.0f, null, false, true),
                "local",
            ),
        )

        for (c in cases) {
            val cfg = RoutingConfig(preset = c.preset, wolMac = "AA:BB:CC:DD:EE:FF")
            val got = DownloadRouter.evaluate(cfg, c.ctx)
            assertEquals(c.expectAction, got.kindTag, "Vector ${c.id} failed: $got")
        }
    }

    @Test
    fun `wol magic packet is 102 bytes with 6 FF bytes and 16 MAC repetitions`() {
        val mac = DownloadRouter.parseMac("AA:BB:CC:DD:EE:FF")
        val pkt = DownloadRouter.buildMagicPacket(mac)
        assertEquals(102, pkt.size)
        for (i in 0 until 6) assertEquals(0xFF.toByte(), pkt[i])
        for (rep in 0 until 16) {
            for (b in 0 until 6) {
                assertEquals(mac[b], pkt[6 + rep * 6 + b])
            }
        }
    }

    @Test
    fun `pending outbox appends and loads deduplicated jobs on NAS`(@TempDir tempDir: File) {
        val files = mutableMapOf<String, ByteArray>()
        val storage = object : RemoteStorage {
            override val protocolName = "Mem"
            override fun testConnection() = Result.success(Unit)
            override fun sizeOf(segments: List<String>) = files[segments.joinToString("/")]?.size?.toLong()
            override fun list(segments: List<String>): List<RemoteEntry> = emptyList()
            override fun put(segments: List<String>, length: Long, openStream: () -> InputStream) = runCatching {
                files[segments.joinToString("/")] = openStream().use { it.readBytes() }
            }
            override fun get(segments: List<String>, target: File, onProgress: (Long, Long) -> Unit) = runCatching {
                val b = files[segments.joinToString("/")] ?: throw IOException("404")
                target.writeBytes(b)
            }
            override fun delete(segments: List<String>) = Result.success(Unit)
            override fun move(from: List<String>, to: List<String>) = Result.success(Unit)
        }

        val job1 = DownloadRouter.PendingJob("j1", 42L, "/m/1", "Kingdom", "/c/1", "Ch 1", "phone", 1000L)
        val job2 = DownloadRouter.PendingJob("j2", 42L, "/m/1", "Kingdom", "/c/2", "Ch 2", "phone", 1001L)

        assertEquals(2, DownloadRouter.appendPendingOutbox(storage, listOf(job1, job2), tempDir).getOrThrow())
        assertEquals(0, DownloadRouter.appendPendingOutbox(storage, listOf(job1), tempDir).getOrThrow())
        assertEquals(listOf(job1, job2), DownloadRouter.loadPendingOutbox(storage, tempDir).getOrThrow())
    }
}
