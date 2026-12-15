package mihon.data.remote

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Phase 6 offline replay benchmark & 48h TTL PredictiveBucket test (pure JVM).
 */
class ReadingPredictorTest {

    @Test
    fun `online reading predictor beats naive recency on habitual reading cadence`() {
        val predictor = OnlineReadingPredictor()
        val lastOpened = LinkedHashMap<String, Long>()
        val baseDay = 1_700_000_000L - (1_700_000_000L % 86_400L)

        var predHits = 0
        var baseHits = 0
        var evalOpens = 0

        for (day in 0L until 21L) {
            val dayStart = baseDay + day * 86_400L
            val events = listOf(
                Triple(dayStart + 8 * 3600L, "MorningNews4koma", DevicePlatform.MOBILE),
                Triple(dayStart + 12 * 3600L, "FillerA-$day", DevicePlatform.MOBILE),
                Triple(dayStart + 15 * 3600L, "FillerB-$day", DevicePlatform.MOBILE),
                Triple(dayStart + 17 * 3600L, "FillerC-$day", DevicePlatform.DESKTOP),
                Triple(dayStart + 21 * 3600L, "EveningSeinen", DevicePlatform.DESKTOP),
            )
            for ((ts, manga, platform) in events) {
                if (day >= 7L && !manga.startsWith("Filler")) {
                    val top2Pred = predictor.predict(ts, platform, topK = 2).map { it.mangaKey }
                    val top2Base = lastOpened.entries.sortedByDescending { it.value }.take(2).map { it.key }
                    predictor.setWarmSet(top2Pred)
                    if (manga in top2Pred) predHits++
                    if (manga in top2Base) baseHits++
                    evalOpens++
                }
                predictor.recordSession(
                    ReadingSession(
                        mangaKey = manga,
                        chapterUrl = "/ch/$day",
                        startedAtSecs = ts,
                        durationSec = 300,
                        pagesRead = 20,
                        devicePlatform = platform,
                        chapterReleasedAtSecs = if (manga == "EveningSeinen") dayStart + 20 * 3600L else null,
                    ),
                )
                lastOpened[manga] = ts
            }
        }

        val predRate = predHits.toDouble() / evalOpens
        val baseRate = baseHits.toDouble() / evalOpens
        assertTrue(
            predRate > baseRate + 0.30,
            "Expected OnlineReadingPredictor ($predRate) to beat naive recency ($baseRate) by >30pp",
        )
        val tel = predictor.telemetry()
        assertTrue(tel.mobileSessions > 0 && tel.desktopSessions > 0)
        assertTrue(tel.platformDivergence > 0.0)
    }

    @Test
    fun `predictive bucket enforces budget and 48h TTL`() {
        val bucket = PredictiveBucket(100L)
        assertTrue(bucket.insert("a", 60L, 1_000L))
        assertTrue(bucket.insert("b", 60L, 2_000L))
        assertFalse("a" in bucket)
        assertTrue("b" in bucket)

        assertEquals(1, bucket.evictExpired(2_000L + PredictiveBucket.PREDICTIVE_TTL_SECS))
        assertFalse("b" in bucket)
    }
}
