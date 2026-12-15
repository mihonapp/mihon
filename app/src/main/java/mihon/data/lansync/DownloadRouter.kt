package mihon.data.lansync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mihon.data.remote.RemoteStorage
import java.io.ByteArrayInputStream
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Pure-Kotlin distributed download routing engine (`queue/2`, Master Blueprint §5).
 *
 * Zero Android framework imports; produces byte-for-byte identical routing decisions to Rust
 * `tm-router` verified against `docs/protocol/vectors/queue-2/routing-rules.json`.
 */
object DownloadRouter {

    enum class NetworkState { LAN, TAILSCALE, CELLULAR, OFFLINE }

    enum class RoutingPreset { OFFLOAD_FIRST, BALANCED, ALWAYS_LOCAL }

    sealed interface OfflineFallback {
        data class WaitForWorkerOnNas(val wolMac: String? = null) : OfflineFallback
        data class FallbackLocalAfterMins(val minutes: Int) : OfflineFallback
        data object PromptUser : OfflineFallback
    }

    sealed interface RouteAction {
        val kindTag: String

        data object Local : RouteAction {
            override val kindTag: String = "local"
        }

        data object WorkerToNas : RouteAction {
            override val kindTag: String = "workerToNas"
        }

        data object WorkerToPeer : RouteAction {
            override val kindTag: String = "workerToPeer"
        }

        data class WaitForWorkerOnNas(val wolMac: String? = null) : RouteAction {
            override val kindTag: String = "waitForWorkerOnNas"
        }

        data class BlockWithPrompt(val reason: String) : RouteAction {
            override val kindTag: String = "blockWithPrompt"
        }
    }

    data class RoutingContext(
        val chapters: Int,
        val seriesCount: Int,
        val network: NetworkState,
        val batteryPct: Int?,
        val batteryTempC: Float?,
        /** Net charging power in watts; `null` or `<= 0f` falls back gracefully to [isCharging]. */
        val chargingWatts: Float?,
        val isCharging: Boolean,
        val workerOnline: Boolean,
    )

    data class RoutingRule(
        val name: String,
        val minChapters: Int? = null,
        val minSeries: Int? = null,
        val network: NetworkState? = null,
        val maxBatteryPct: Int? = null,
        val minBatteryTempC: Float? = null,
        val minChargingWatts: Float? = null,
        val preferWorker: Boolean = true,
        val offlineFallback: OfflineFallback = OfflineFallback.WaitForWorkerOnNas(),
    ) {
        fun matches(ctx: RoutingContext): Boolean {
            if (minChapters != null && ctx.chapters < minChapters) return false
            if (minSeries != null && ctx.seriesCount < minSeries) return false
            if (network != null && ctx.network != network) return false
            if (maxBatteryPct != null) {
                val pct = ctx.batteryPct ?: return false
                if (pct > maxBatteryPct) return false
            }
            if (minBatteryTempC != null) {
                val temp = ctx.batteryTempC ?: return false
                if (temp < minBatteryTempC) return false
            }
            if (minChargingWatts != null) {
                val ok = if (ctx.chargingWatts != null && ctx.chargingWatts > 0f) {
                    ctx.chargingWatts >= minChargingWatts
                } else {
                    ctx.isCharging
                }
                if (!ok) return false
            }
            return true
        }
    }

    data class RoutingConfig(
        val preset: RoutingPreset = RoutingPreset.OFFLOAD_FIRST,
        val customRules: List<RoutingRule> = emptyList(),
        val wolMac: String? = null,
    )

    private fun checkLocalSafetyGates(ctx: RoutingContext): String? {
        val temp = ctx.batteryTempC
        if (temp != null && temp >= 40.0f) {
            return "Battery temperature is %.1f°C (>= 40.0°C). Wait for PC or let device cool?".format(temp)
        }
        val pct = ctx.batteryPct
        if (pct != null) {
            if (pct < 20) {
                return "Battery is at $pct% (< 20%). Queue for PC or wait for charger?"
            }
            if (pct <= 30) {
                val effectivelyCharging = if (ctx.chargingWatts != null && ctx.chargingWatts > 0f) {
                    true
                } else {
                    ctx.isCharging
                }
                if (!effectivelyCharging) {
                    return "Battery is at $pct% (20–30% band) and not charging. Queue for PC or plug in?"
                }
            }
        }
        return null
    }

    fun evaluate(config: RoutingConfig, ctx: RoutingContext): RouteAction {
        for (rule in config.customRules) {
            if (rule.matches(ctx)) {
                if (rule.preferWorker) {
                    if (ctx.workerOnline) return RouteAction.WorkerToNas
                    return when (val fb = rule.offlineFallback) {
                        is OfflineFallback.WaitForWorkerOnNas ->
                            RouteAction.WaitForWorkerOnNas(fb.wolMac ?: config.wolMac)
                        is OfflineFallback.FallbackLocalAfterMins -> {
                            val gate = checkLocalSafetyGates(ctx)
                            if (gate != null) RouteAction.BlockWithPrompt(gate) else RouteAction.Local
                        }
                        OfflineFallback.PromptUser ->
                            RouteAction.BlockWithPrompt("Rule '${rule.name}' prefers PC worker, but PC is offline.")
                    }
                }
                val gate = checkLocalSafetyGates(ctx)
                return if (gate != null) RouteAction.BlockWithPrompt(gate) else RouteAction.Local
            }
        }

        return when (config.preset) {
            RoutingPreset.ALWAYS_LOCAL -> RouteAction.Local
            RoutingPreset.OFFLOAD_FIRST -> {
                if (ctx.workerOnline) {
                    RouteAction.WorkerToNas
                } else {
                    RouteAction.WaitForWorkerOnNas(config.wolMac)
                }
            }
            RoutingPreset.BALANCED -> {
                val isHeavy = ctx.chapters >= 20 || ctx.seriesCount >= 3
                if (isHeavy) {
                    if (ctx.workerOnline) {
                        RouteAction.WorkerToNas
                    } else {
                        RouteAction.WaitForWorkerOnNas(config.wolMac)
                    }
                } else {
                    val gate = checkLocalSafetyGates(ctx)
                    when {
                        gate != null && ctx.workerOnline -> RouteAction.WorkerToNas
                        gate != null -> RouteAction.BlockWithPrompt(gate)
                        else -> RouteAction.Local
                    }
                }
            }
        }
    }

    // ---- Wake-on-LAN ----

    fun parseMac(mac: String): ByteArray {
        val parts = mac.trim().split(':', '-')
        require(parts.size == 6) { "Invalid MAC address: $mac" }
        return ByteArray(6) { i ->
            val p = parts[i]
            require(p.length in 1..2) { "Invalid MAC octet: $p" }
            val v = p.toInt(16)
            require(v in 0..255) { "Invalid MAC octet value: $p" }
            v.toByte()
        }
    }

    fun buildMagicPacket(mac: ByteArray): ByteArray {
        require(mac.size == 6) { "MAC must be 6 bytes" }
        val pkt = ByteArray(102)
        for (i in 0 until 6) pkt[i] = 0xFF.toByte()
        for (rep in 0 until 16) {
            mac.copyInto(pkt, 6 + rep * 6)
        }
        return pkt
    }

    fun sendWol(macStr: String): Result<Unit> = runCatching {
        val pkt = buildMagicPacket(parseMac(macStr))
        DatagramSocket().use { socket ->
            socket.broadcast = true
            val addr = InetAddress.getByName("255.255.255.255")
            socket.send(DatagramPacket(pkt, pkt.size, addr, 9))
        }
    }

    // ---- NAS Pending Outbox (.tachimana/queue/pending.jsonl) ----

    val OUTBOX_SEGMENTS: List<String> = listOf(".tachimana", "queue", "pending.jsonl")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class PendingJob(
        val id: String,
        val sourceId: Long,
        val mangaUrl: String,
        val mangaTitle: String,
        val chapterUrl: String,
        val chapterName: String,
        val requestedBy: String,
        val queuedAt: Long,
    )

    fun appendPendingOutbox(
        storage: RemoteStorage,
        newJobs: List<PendingJob>,
        tempDir: File,
    ): Result<Int> = runCatching {
        val existing = loadPendingOutbox(storage, tempDir).getOrThrow().toMutableList()
        var added = 0
        for (job in newJobs) {
            if (existing.none { it.id == job.id }) {
                existing += job
                added++
            }
        }
        if (added > 0) {
            val payload = existing.joinToString("\n", postfix = "\n") { json.encodeToString(it) }
                .toByteArray(Charsets.UTF_8)
            storage.put(OUTBOX_SEGMENTS, payload.size.toLong()) { ByteArrayInputStream(payload) }.getOrThrow()
        }
        added
    }

    fun loadPendingOutbox(storage: RemoteStorage, tempDir: File): Result<List<PendingJob>> = runCatching {
        if (storage.sizeOf(OUTBOX_SEGMENTS) == null) return@runCatching emptyList()
        tempDir.mkdirs()
        val tmp = File(tempDir, "pending.jsonl")
        try {
            storage.get(OUTBOX_SEGMENTS, tmp).getOrThrow()
            tmp.readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .mapNotNull { line -> runCatching { json.decodeFromString<PendingJob>(line) }.getOrNull() }
        } finally {
            tmp.delete()
        }
    }
}
