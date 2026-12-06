package com.ryko.app.data.anilist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class GenreStatistic(
    val genreName: String,
    val titleCount: Int,
    val percentage: Float,
    val colorKey: String
)

data class GenreStatistics(
    val totalTitles: Int,
    val totalGenres: Int,
    val topGenre: String?,
    val statistics: List<GenreStatistic>
)

data class GenreStatisticsLoad(
    val statistics: GenreStatistics,
    val isComplete: Boolean,
    val pagesLoaded: Int,
    val totalPages: Int,
    val error: String? = null
)

object GenreStatisticsCalculator {
    fun calculateGenreStatistics(media: List<GenreMediaRecord>): GenreStatistics {
        val uniqueMedia = media.filter { it.id > 0 }.distinctBy { it.id }
        val displayNames = linkedMapOf<String, String>()
        val counts = linkedMapOf<String, Int>()

        uniqueMedia.forEach { item ->
            item.genres.mapNotNull { raw ->
                val display = raw.trim().replace(Regex("\\s+"), " ")
                if (display.isBlank()) null else display.lowercase() to display
            }.distinctBy { it.first }.forEach { (key, display) ->
                displayNames.putIfAbsent(key, display)
                counts[key] = (counts[key] ?: 0) + 1
            }
        }

        val total = uniqueMedia.size
        val statistics = counts.map { (key, count) ->
            GenreStatistic(
                genreName = displayNames[key] ?: key,
                titleCount = count,
                percentage = if (total == 0) 0f else count * 100f / total,
                colorKey = key
            )
        }.sortedWith(compareByDescending<GenreStatistic> { it.titleCount }.thenBy { it.genreName.lowercase() })

        return GenreStatistics(total, statistics.size, statistics.firstOrNull()?.genreName, statistics)
    }
}

object GenreStatisticsRepository {
    suspend fun load(
        type: String,
        forceRefresh: Boolean = false,
        onProgress: (Int, Int) -> Unit,
        onPartial: (GenreStatisticsLoad) -> Unit = {}
    ): GenreStatisticsLoad {
        if (!forceRefresh) {
            AniListClient.readGenreStatisticsCache(type)?.let { cached ->
                return decodeCached(cached)
            }
        }

        // Every catalogue page is cached independently by AniListClient.request().
        // Replaying cached pages is fast; the first uncached page is where a resumed
        // scan continues after an interruption or process death.
        val records = linkedMapOf<Int, GenreMediaRecord>()
        var page = 1
        var pagesLoaded = 0
        var totalPages = 1
        var complete = false
        var error: String? = null

        try {
            while (true) {
                val wasCached = !forceRefresh && AniListClient.isGenreCataloguePageCached(type, page)
                val response = AniListClient.genreCataloguePage(type, page, forceRefresh)
                response.records.forEach { records.putIfAbsent(it.id, it) }
                pagesLoaded++
                totalPages = response.lastPage.coerceAtLeast(page)

                val partialStatistics = withContext(Dispatchers.Default) {
                    GenreStatisticsCalculator.calculateGenreStatistics(records.values.toList())
                }
                onProgress(page, totalPages)
                onPartial(
                    GenreStatisticsLoad(
                        statistics = partialStatistics,
                        isComplete = false,
                        pagesLoaded = pagesLoaded,
                        totalPages = totalPages
                    )
                )

                if (!response.hasNextPage) {
                    complete = true
                    break
                }
                // Do not wait between cached pages. Keep a conservative pause only
                // when the next page was not already stored locally.
                if (!wasCached) delay(1_100)
                page++
            }
        } catch (exception: Exception) {
            error = exception.message ?: "Unable to finish loading catalogue statistics."
        }

        val calculated = withContext(Dispatchers.Default) {
            GenreStatisticsCalculator.calculateGenreStatistics(records.values.toList())
        }
        val load = GenreStatisticsLoad(calculated, complete, pagesLoaded, totalPages, error)
        if (complete) AniListClient.writeGenreStatisticsCache(type, encodeCached(load))
        onPartial(load)
        return load
    }

    private fun encodeCached(load: GenreStatisticsLoad): String {
        val root = JSONObject()
            .put("totalTitles", load.statistics.totalTitles)
            .put("totalGenres", load.statistics.totalGenres)
            .put("topGenre", load.statistics.topGenre ?: JSONObject.NULL)
            .put("pagesLoaded", load.pagesLoaded)
            .put("totalPages", load.totalPages)
        val rows = JSONArray()
        load.statistics.statistics.forEach { genre ->
            rows.put(JSONObject()
                .put("name", genre.genreName)
                .put("count", genre.titleCount)
                .put("percentage", genre.percentage.toDouble())
                .put("colorKey", genre.colorKey))
        }
        return root.put("statistics", rows).toString()
    }

    private fun decodeCached(payload: String): GenreStatisticsLoad {
        val root = JSONObject(payload)
        val rows = root.optJSONArray("statistics") ?: JSONArray()
        val statistics = (0 until rows.length()).mapNotNull { index ->
            val item = rows.optJSONObject(index) ?: return@mapNotNull null
            GenreStatistic(
                genreName = item.optString("name"),
                titleCount = item.optInt("count"),
                percentage = item.optDouble("percentage").toFloat(),
                colorKey = item.optString("colorKey")
            )
        }
        val stats = GenreStatistics(
            totalTitles = root.optInt("totalTitles"),
            totalGenres = root.optInt("totalGenres"),
            topGenre = root.optString("topGenre").takeIf { it.isNotBlank() && it != "null" },
            statistics = statistics
        )
        return GenreStatisticsLoad(stats, true, root.optInt("pagesLoaded"), root.optInt("totalPages"))
    }
}
