package com.ryko.app.data.anilist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaOriginClassifierTest {

    @Test
    fun mapsOnlyExplicitMalMangaTypes() {
        assertEquals(MangaType.MANGA, MangaTypeClassifier.typeFromApiValue("Manga"))
        assertEquals(MangaType.MANHWA, MangaTypeClassifier.typeFromApiValue("Manhwa"))
        assertEquals(MangaType.MANHUA, MangaTypeClassifier.typeFromApiValue("Manhua"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Novel"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("One-shot"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Doujinshi"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Korea"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Webtoon"))
    }

    @Test
    fun exactMALTitleAliasCanMatchWhenAniListHasNoMalId() {
        val result = resolveMalSearchCandidates(
            candidates = listOf(
                MalSearchCandidate(
                    malId = 123,
                    type = MangaType.MANHWA,
                    titles = setOf("The Beginning After the End", "TBATE"),
                    year = 2018
                )
            ),
            aliases = setOf("TBATE", "Beginning After the End"),
            year = 2018
        )
        assertEquals(MangaType.MANHWA, result.type)
        assertEquals(MangaClassificationStatus.SUPPORTED, result.status)
        assertTrue(result.evidence.contains("123"))
    }

    @Test
    fun titleMatchingIsExactAfterNormalizationAndDoesNotUseFuzzySimilarity() {
        val result = resolveMalSearchCandidates(
            candidates = listOf(
                MalSearchCandidate(123, MangaType.MANHWA, setOf("Solo Leveling: Ragnarok"), 2024)
            ),
            aliases = setOf("Solo Leveling"),
            year = 2024
        )
        assertEquals(MangaType.UNKNOWN, result.type)
        assertEquals(MangaClassificationStatus.UNKNOWN, result.status)
    }

    @Test
    fun yearDisambiguatesMultipleExactMALMatches() {
        val result = resolveMalSearchCandidates(
            candidates = listOf(
                MalSearchCandidate(10, MangaType.MANGA, setOf("Example"), 2001),
                MalSearchCandidate(20, MangaType.MANHWA, setOf("Example"), 2021)
            ),
            aliases = setOf("Example"),
            year = 2021
        )
        assertEquals(MangaType.MANHWA, result.type)
        assertTrue(result.evidence.contains("20"))
    }

    @Test
    fun ambiguousExactTitleDoesNotGuess() {
        val result = resolveMalSearchCandidates(
            candidates = listOf(
                MalSearchCandidate(10, MangaType.MANGA, setOf("Example"), null),
                MalSearchCandidate(20, MangaType.MANHWA, setOf("Example"), null)
            ),
            aliases = setOf("Example"),
            year = null
        )
        assertEquals(MangaType.UNKNOWN, result.type)
        assertEquals(MangaClassificationStatus.REVIEW, result.status)
        assertFalse(result.isKnown)
    }

    @Test
    fun unknownAndNovelTypesAreNotClassifiedAsComic() {
        val result = resolveMalSearchCandidates(
            candidates = listOf(
                MalSearchCandidate(10, MangaType.UNKNOWN, setOf("Example Novel"), 2022)
            ),
            aliases = setOf("Example Novel"),
            year = 2022
        )
        assertEquals(MangaType.UNKNOWN, result.type)
    }

    @Test
    fun duplicateSearchResultsForSameMalIdAreDeduplicated() {
        val result = resolveMalSearchCandidates(
            candidates = listOf(
                MalSearchCandidate(10, MangaType.MANHUA, setOf("Example"), 2022),
                MalSearchCandidate(10, MangaType.MANHUA, setOf("Example"), 2022)
            ),
            aliases = setOf("Example"),
            year = 2022
        )
        assertEquals(MangaType.MANHUA, result.type)
    }
}
