package mihon.data.remote

import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference

/** Active storage endpoint mode (blueprint §3.1 & §3.3). */
enum class EndpointMode(val prefetchAhead: Int, val keepBehind: Int) {
    /** Primary LAN endpoint reachable: full speed, 10-chapter prefetch window. */
    LAN(prefetchAhead = 10, keepBehind = 2),

    /** Remote/Tailscale fallback active: conservative 2-chapter prefetch window. */
    REMOTE(prefetchAhead = 2, keepBehind = 1),

    /** Neither endpoint reachable. */
    OFFLINE(prefetchAhead = 0, keepBehind = 0),
}

/**
 * Dual-endpoint [RemoteStorage] wrapper (blueprint §3.1): probes [primary] (LAN) with a tight
 * 500–800 ms timeout (default 700 ms) and switches silently to [fallback] (Remote/Tailscale) when
 * LAN is unreachable. Pure Kotlin (zero Android imports).
 */
class DualEndpointStorage(
    private val primary: RemoteStorage,
    private val fallback: RemoteStorage?,
    private val lanProbeTimeoutMs: Long = DEFAULT_LAN_PROBE_TIMEOUT_MS,
) : RemoteStorage {

    private val _mode = AtomicReference(EndpointMode.LAN)

    val activeMode: EndpointMode
        get() = _mode.get()

    override val protocolName: String
        get() = when (activeMode) {
            EndpointMode.REMOTE -> "${fallback?.protocolName ?: primary.protocolName} (Remote)"
            EndpointMode.LAN -> "${primary.protocolName} (LAN)"
            EndpointMode.OFFLINE -> "${primary.protocolName} (Offline)"
        }

    @Volatile
    private var lastLanOkMs: Long = 0L

    private fun lanProbeIsFresh(): Boolean {
        val last = lastLanOkMs
        return last > 0L && (System.currentTimeMillis() - last) < LAN_PROBE_CACHE_TTL_MS
    }

    private fun markLanOk() {
        lastLanOkMs = System.currentTimeMillis()
        _mode.set(EndpointMode.LAN)
    }

    /** Probes primary (LAN) first, then fallback (Remote), updating [activeMode]. */
    fun reprobe(): EndpointMode {
        if (primary.probe(lanProbeTimeoutMs)) {
            markLanOk()
            return EndpointMode.LAN
        }
        lastLanOkMs = 0L
        if (fallback != null && fallback.probe(maxOf(lanProbeTimeoutMs, 2000L))) {
            _mode.set(EndpointMode.REMOTE)
            return EndpointMode.REMOTE
        }
        _mode.set(EndpointMode.OFFLINE)
        return EndpointMode.OFFLINE
    }

    private fun <T> withFailoverResult(op: (RemoteStorage) -> Result<T>): Result<T> {
        if (activeMode == EndpointMode.REMOTE && fallback != null) {
            val res = op(fallback)
            if (res.isSuccess) return res
            // Check if we returned to LAN before failing.
            if (primary.probe(lanProbeTimeoutMs)) {
                markLanOk()
                return op(primary)
            }
            _mode.set(EndpointMode.OFFLINE)
            return res
        }

        val primaryReachable = fallback == null || lanProbeIsFresh() || primary.probe(lanProbeTimeoutMs)
        if (primaryReachable) {
            val res = op(primary)
            if (res.isSuccess) {
                markLanOk()
                return res
            }
            lastLanOkMs = 0L
            if (fallback == null) {
                _mode.set(EndpointMode.OFFLINE)
                return res
            }
        } else {
            lastLanOkMs = 0L
        }

        val fb = fallback
        val fbRes = op(fb)
        if (fbRes.isSuccess) {
            _mode.set(EndpointMode.REMOTE)
        } else {
            _mode.set(EndpointMode.OFFLINE)
        }
        return fbRes
    }

    private fun <T> withFailoverNullable(op: (RemoteStorage) -> T?): T? {
        if (activeMode == EndpointMode.REMOTE && fallback != null) {
            return op(fallback)
        }
        if (fallback == null || lanProbeIsFresh() || primary.probe(lanProbeTimeoutMs)) {
            markLanOk()
            return op(primary)
        }
        lastLanOkMs = 0L
        val res = op(fallback)
        if (res != null || fallback.probe(maxOf(lanProbeTimeoutMs, 2000L))) {
            _mode.set(EndpointMode.REMOTE)
        } else {
            _mode.set(EndpointMode.OFFLINE)
        }
        return res
    }

    override fun testConnection(): Result<Unit> = withFailoverResult { it.testConnection() }

    override fun probe(timeoutMs: Long): Boolean = reprobe() != EndpointMode.OFFLINE

    override fun sizeOf(segments: List<String>): Long? = withFailoverNullable { it.sizeOf(segments) }

    override fun list(segments: List<String>): List<RemoteEntry>? = withFailoverNullable { it.list(segments) }

    override fun put(segments: List<String>, length: Long, openStream: () -> InputStream): Result<Unit> =
        withFailoverResult { it.put(segments, length, openStream) }

    override fun get(
        segments: List<String>,
        target: File,
        onProgress: (bytesRead: Long, total: Long) -> Unit,
    ): Result<Unit> = withFailoverResult { it.get(segments, target, onProgress) }

    override fun getRange(
        segments: List<String>,
        start: Long,
        endInclusive: Long,
        maxBytes: Long,
    ): Result<RangeResult> = withFailoverResult { it.getRange(segments, start, endInclusive, maxBytes) }

    override fun delete(segments: List<String>): Result<Unit> = withFailoverResult { it.delete(segments) }

    override fun move(from: List<String>, to: List<String>): Result<Unit> =
        withFailoverResult { it.move(from, to) }

    companion object {
        const val DEFAULT_LAN_PROBE_TIMEOUT_MS = 700L
        const val LAN_PROBE_CACHE_TTL_MS = 10_000L
    }
}
