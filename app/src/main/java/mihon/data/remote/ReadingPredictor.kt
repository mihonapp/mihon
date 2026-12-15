package mihon.data.remote

import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Pure-Kotlin on-device predictive reading engine (Master Blueprint §3.4 & Phase 6).
 *
 * Mirrors Rust `tm-predict`: swappable [ReadingPredictor] interface, `devicePlatform`-tagged
 * [ReadingSession] telemetry, interpretable online logistic learner ([OnlineReadingPredictor]),
 * live Cache Hit Rate & platform-divergence telemetry, and 48h TTL [PredictiveBucket].
 * Zero Android framework imports.
 */
enum class DevicePlatform { MOBILE, DESKTOP }

data class ReadingSession(
    val mangaKey: String,
    val chapterUrl: String,
    val startedAtSecs: Long,
    val durationSec: Int,
    val pagesRead: Int,
    val devicePlatform: DevicePlatform,
    val chapterReleasedAtSecs: Long? = null,
    val genres: List<String> = emptyList(),
)

data class Prediction(
    val mangaKey: String,
    val score: Double,
    val chaptersToWarm: Int,
)

data class PredictorTelemetry(
    val totalOpens: Long,
    val cacheHits: Long,
    val hitRate: Double,
    val mobileSessions: Long,
    val desktopSessions: Long,
    val platformDivergence: Double,
)

interface ReadingPredictor {
    fun recordSession(session: ReadingSession)
    fun predict(nowEpochSecs: Long, platform: DevicePlatform, topK: Int = 5): List<Prediction>
    fun telemetry(): PredictorTelemetry
}

class OnlineReadingPredictor : ReadingPredictor {

    private data class SeriesStats(
        var lastOpened: Long = 0L,
        var sessions: Long = 0L,
        val hourHist: IntArray = IntArray(24),
        val dowHist: IntArray = IntArray(7),
        var totalChaptersInSittings: Double = 0.0,
        var sittings: Double = 0.0,
        var fastReleaseOpens: Int = 0,
        var releaseOpens: Int = 0,
        var mobileCount: Long = 0L,
        var desktopCount: Long = 0L,
    )

    private val series = LinkedHashMap<String, SeriesStats>()
    private val weights = doubleArrayOf(0.8, 1.4, 1.1, 0.7, 0.9, 0.6)
    private val learningRate = 0.08
    private var totalOpens = 0L
    private var cacheHits = 0L
    private var mobileSessions = 0L
    private var desktopSessions = 0L
    private var lastWarmSet: Set<String> = emptySet()

    fun setWarmSet(mangaKeys: Collection<String>) {
        lastWarmSet = mangaKeys.toSet()
    }

    private fun hourOf(epochSecs: Long): Int = Math.floorMod(Math.floorDiv(epochSecs, 3600L), 24L).toInt()

    private fun dowOf(epochSecs: Long): Int = Math.floorMod(Math.floorDiv(epochSecs, 86_400L) + 4L, 7L).toInt()

    private fun sigmoid(x: Double): Double = 1.0 / (1.0 + exp(-x))

    private fun features(st: SeriesStats, nowEpochSecs: Long, platform: DevicePlatform): DoubleArray {
        val ageHours = (nowEpochSecs - st.lastOpened).coerceAtLeast(0L).toDouble() / 3600.0
        val recency = exp(-ageHours / 36.0)

        val h = hourOf(nowEpochSecs)
        val hourHits = st.hourHist[h] + st.hourHist[(h + 23) % 24] / 2.0 + st.hourHist[(h + 1) % 24] / 2.0
        val total = st.sessions.coerceAtLeast(1L).toDouble()
        val tod = (hourHits / total).coerceIn(0.0, 1.0)

        val d = dowOf(nowEpochSecs)
        val dow = (st.dowHist[d].toDouble() / total).coerceIn(0.0, 1.0)

        val binge = if (st.sittings > 0.0) {
            ((st.totalChaptersInSittings / st.sittings) / 5.0).coerceIn(0.0, 1.0)
        } else {
            0.2
        }

        val releaseResp = if (st.releaseOpens > 0) {
            (st.fastReleaseOpens.toDouble() / st.releaseOpens.toDouble()).coerceIn(0.0, 1.0)
        } else {
            0.0
        }

        val platMatch = when (platform) {
            DevicePlatform.MOBILE -> (st.mobileCount.toDouble() / total).coerceIn(0.0, 1.0)
            DevicePlatform.DESKTOP -> (st.desktopCount.toDouble() / total).coerceIn(0.0, 1.0)
        }

        return doubleArrayOf(recency, tod, dow, binge, releaseResp, platMatch)
    }

    private fun scoreFeatures(feats: DoubleArray): Double {
        var dot = 0.0
        for (i in weights.indices) dot += weights[i] * feats[i]
        return sigmoid(dot - 1.5)
    }

    private fun updateOnline(feats: DoubleArray, label: Double) {
        val err = label - scoreFeatures(feats)
        for (i in weights.indices) {
            weights[i] = (weights[i] + learningRate * err * feats[i]).coerceIn(0.05, 5.0)
        }
    }

    override fun recordSession(session: ReadingSession) {
        totalOpens++
        if (session.mangaKey in lastWarmSet) cacheHits++
        when (session.devicePlatform) {
            DevicePlatform.MOBILE -> mobileSessions++
            DevicePlatform.DESKTOP -> desktopSessions++
        }

        series[session.mangaKey]?.let { existing ->
            updateOnline(features(existing, session.startedAtSecs, session.devicePlatform), 1.0)
        }
        val negKey = predict(session.startedAtSecs, session.devicePlatform, 3)
            .firstOrNull { it.mangaKey != session.mangaKey }?.mangaKey
        if (negKey != null) {
            series[negKey]?.let { negSt ->
                updateOnline(features(negSt, session.startedAtSecs, session.devicePlatform), 0.0)
            }
        }

        val st = series.getOrPut(session.mangaKey) { SeriesStats() }
        val sameSitting = st.lastOpened > 0L && (session.startedAtSecs - st.lastOpened) in 0L..3600L
        if (!sameSitting) st.sittings += 1.0
        st.totalChaptersInSittings += 1.0
        st.lastOpened = maxOf(st.lastOpened, session.startedAtSecs)
        st.sessions++
        st.hourHist[hourOf(session.startedAtSecs)]++
        st.dowHist[dowOf(session.startedAtSecs)]++
        session.chapterReleasedAtSecs?.let { rel ->
            st.releaseOpens++
            if (session.startedAtSecs - rel in 0L..(6L * 3600L)) {
                st.fastReleaseOpens++
            }
        }
        when (session.devicePlatform) {
            DevicePlatform.MOBILE -> st.mobileCount++
            DevicePlatform.DESKTOP -> st.desktopCount++
        }
    }

    override fun predict(nowEpochSecs: Long, platform: DevicePlatform, topK: Int): List<Prediction> =
        series.entries
            .map { (key, st) ->
                val score = scoreFeatures(features(st, nowEpochSecs, platform))
                val bingeAvg = if (st.sittings > 0.0) st.totalChaptersInSittings / st.sittings else 1.0
                Prediction(
                    mangaKey = key,
                    score = score,
                    chaptersToWarm = bingeAvg.roundToInt().coerceIn(1, 3),
                )
            }
            .sortedWith(compareByDescending<Prediction> { it.score }.thenBy { it.mangaKey })
            .take(topK)

    override fun telemetry(): PredictorTelemetry {
        val mobileSet = series.filterValues { it.mobileCount > 0L }.keys
        val desktopSet = series.filterValues { it.desktopCount > 0L }.keys
        val union = (mobileSet + desktopSet).size
        val divergence = if (union == 0) 0.0 else 1.0 - (mobileSet.intersect(desktopSet).size.toDouble() / union)
        return PredictorTelemetry(
            totalOpens = totalOpens,
            cacheHits = cacheHits,
            hitRate = if (totalOpens > 0L) cacheHits.toDouble() / totalOpens else 0.0,
            mobileSessions = mobileSessions,
            desktopSessions = desktopSessions,
            platformDivergence = divergence,
        )
    }
}

/** Strict-budget, 48-hour TTL predictive cache bucket (blueprint §3.3). */
class PredictiveBucket(private val budgetBytes: Long) {

    data class Entry(val key: String, val bytes: Long, val warmedAtSecs: Long)

    private val entries = LinkedHashMap<String, Entry>()

    val totalBytes: Long
        get() = entries.values.sumOf { it.bytes }

    fun insert(key: String, bytes: Long, warmedAtSecs: Long): Boolean {
        if (bytes > budgetBytes) return false
        entries[key] = Entry(key, bytes, warmedAtSecs)
        while (totalBytes > budgetBytes) {
            val oldest = entries.values.minByOrNull { it.warmedAtSecs }?.key ?: break
            entries.remove(oldest)
        }
        return true
    }

    fun evictExpired(nowEpochSecs: Long): Int {
        val before = entries.size
        entries.entries.removeIf { (_, e) -> nowEpochSecs - e.warmedAtSecs >= PREDICTIVE_TTL_SECS }
        return before - entries.size
    }

    operator fun contains(key: String): Boolean = key in entries

    companion object {
        const val PREDICTIVE_TTL_SECS: Long = 48L * 3600L
    }
}
