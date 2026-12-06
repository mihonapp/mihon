package com.ryko.app.data.anilist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenreStatisticsCalculatorTest {
    @Test
    fun removesDuplicateIdsAndNormalizesGenreNames() {
        val result = GenreStatisticsCalculator.calculateGenreStatistics(
            listOf(
                GenreMediaRecord(1, listOf("Action", " fantasy ")),
                GenreMediaRecord(1, listOf("ACTION")),
                GenreMediaRecord(2, listOf(" action ", "Fantasy"))
            )
        )
        assertEquals(2, result.totalTitles)
        assertEquals(2, result.totalGenres)
        assertEquals(2, result.statistics.first { it.colorKey == "action" }.titleCount)
        assertEquals(2, result.statistics.first { it.colorKey == "fantasy" }.titleCount)
    }

    @Test
    fun percentagesUseUniqueTitleCountAndAllowOverlappingGenres() {
        val result = GenreStatisticsCalculator.calculateGenreStatistics(
            listOf(
                GenreMediaRecord(1, listOf("Action", "Fantasy")),
                GenreMediaRecord(2, listOf("Action"))
            )
        )
        assertEquals(100f, result.statistics.first { it.colorKey == "action" }.percentage, 0.01f)
        assertEquals(50f, result.statistics.first { it.colorKey == "fantasy" }.percentage, 0.01f)
        assertEquals(150f, result.statistics.sumOf { it.percentage.toDouble() }.toFloat(), 0.01f)
    }

    @Test
    fun emptyCatalogueReturnsEmptyStatistics() {
        val result = GenreStatisticsCalculator.calculateGenreStatistics(emptyList())
        assertEquals(0, result.totalTitles)
        assertEquals(0, result.totalGenres)
        assertNull(result.topGenre)
    }
}
