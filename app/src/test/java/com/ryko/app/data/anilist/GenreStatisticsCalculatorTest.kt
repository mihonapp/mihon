package com.ryko.app.data.anilist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryGenreClassifierTest {
    @Test
    fun groupsGenresAndTagsIntoBroadCategories() {
        val result = EntryGenreClassifier.classify(
            listOf("Action", "Fantasy"),
            listOf(AniTag("Swordplay", 90), AniTag("Magic", 85), AniTag("Dragons", 80))
        )
        assertTrue(result.any { it.id == "action" })
        assertTrue(result.any { it.id == "fantasy" })
    }

    @Test
    fun ignoresUnknownTagsInsteadOfInventingCategories() {
        val result = EntryGenreClassifier.classify(emptyList(), listOf(AniTag("Unknown metadata", 99)))
        assertTrue(result.isEmpty())
    }

    @Test
    fun duplicateTagEvidenceIsCountedOnce() {
        val result = EntryGenreClassifier.classify(
            emptyList(), listOf(AniTag("Magic", 90), AniTag(" magic ", 90))
        )
        assertEquals(1, result.first { it.id == "fantasy" }.matchedTags.size)
    }
}