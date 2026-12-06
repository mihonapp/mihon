package com.ryko.app.data.anilist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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
    suspend fun load(type: String, onProgress: (Int, Int) -> Unit): GenreStatisticsLoad {
        val records = linkedMapOf<Int, GenreMediaRecord>()
        var page = 1
        var pagesLoaded = 0
        var totalPages = 1
        var complete = false
        var error: String? = null
        try {
            while (true) {
                val response = AniListClient.genreCataloguePage(type, page)
                response.records.forEach { records.putIfAbsent(it.id, it) }
                pagesLoaded++
                totalPages = response.lastPage.coerceAtLeast(page)
                onProgress(page, totalPages)
                if (!response.hasNextPage) {
                    complete = true
                    break
                }
                page++
                delay(1_100)
            }
        } catch (exception: Exception) {
            error = exception.message ?: "Unable to finish loading catalogue statistics."
        }
        val calculated = withContext(Dispatchers.Default) {
            GenreStatisticsCalculator.calculateGenreStatistics(records.values.toList())
        }
        return GenreStatisticsLoad(
            statistics = calculated,
            isComplete = complete,
            pagesLoaded = pagesLoaded,
            totalPages = totalPages,
            error = error
        )
    }
}
