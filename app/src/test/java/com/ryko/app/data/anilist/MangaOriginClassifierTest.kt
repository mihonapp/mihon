package com.ryko.app.data.anilist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaOriginClassifierTest {

    @Test
    fun mapsOnlyExplicitCatalogueTypeValues() {
        assertEquals(MangaType.MANGA, MangaTypeClassifier.typeFromApiValue("Manga"))
        assertEquals(MangaType.MANHWA, MangaTypeClassifier.typeFromApiValue("Manhwa"))
        assertEquals(MangaType.MANHUA, MangaTypeClassifier.typeFromApiValue("Manhua"))
        assertEquals(MangaType.MANHWA, MangaTypeClassifier.typeFromApiValue("MANHWA"))
    }

    @Test
    fun rejectsCountryLanguageAndPlatformShortcuts() {
        listOf("JP", "KR", "CN", "TW", "HK", "ja", "ko", "zh", "zh-hk", "en", "Webtoon")
            .forEach { hint ->
                assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue(hint))
            }
    }

    @Test
    fun oneExactIdSourceIsSupportedButNotVerified() {
        val result = resolveCatalogueEvidence(
            listOf(CatalogueTypeEvidence("MyAnimeList", MangaType.MANHWA, true, "MAL ID 123"))
        )
        assertEquals(MangaType.MANHWA, result.type)
        assertEquals(MangaClassificationStatus.SUPPORTED, result.status)
        assertTrue(result.isKnown)
    }

    @Test
    fun twoAgreeingExactIdSourcesAreVerified() {
        val result = resolveCatalogueEvidence(
            listOf(
                CatalogueTypeEvidence("MyAnimeList", MangaType.MANHWA, true, "MAL ID 123"),
                CatalogueTypeEvidence("Kitsu", MangaType.MANHWA, true, "Kitsu ID 456")
            )
        )
        assertEquals(MangaType.MANHWA, result.type)
        assertEquals(MangaClassificationStatus.VERIFIED, result.status)
        assertTrue(result.confidence >= 0.9f)
    }

    @Test
    fun conflictingExplicitSourcesRequireReview() {
        val result = resolveCatalogueEvidence(
            listOf(
                CatalogueTypeEvidence("MyAnimeList", MangaType.MANHWA, true, "MAL ID 123"),
                CatalogueTypeEvidence("Kitsu", MangaType.MANGA, true, "Kitsu ID 456")
            )
        )
        assertEquals(MangaType.UNKNOWN, result.type)
        assertEquals(MangaClassificationStatus.REVIEW, result.status)
        assertFalse(result.isKnown)
    }

    @Test
    fun titleAndYearCandidateCannotClassifyWithoutExactIdEvidence() {
        val result = resolveCatalogueEvidence(
            listOf(CatalogueTypeEvidence("MangaUpdates", MangaType.MANHUA, false, "unique title/year match"))
        )
        assertEquals(MangaType.UNKNOWN, result.type)
        assertEquals(MangaClassificationStatus.UNKNOWN, result.status)
    }

    @Test
    fun identityConflictRequiresReviewEvenWhenTypesAgree() {
        val result = resolveCatalogueEvidence(
            listOf(
                CatalogueTypeEvidence("MyAnimeList", MangaType.MANHWA, true, "MAL ID 123"),
                CatalogueTypeEvidence("MangaUpdates", MangaType.MANHWA, true, "MU ID 456")
            ),
            identityConflict = true
        )
        assertEquals(MangaType.UNKNOWN, result.type)
        assertEquals(MangaClassificationStatus.REVIEW, result.status)
    }

    @Test
    fun unsupportedTypesDoNotBecomeMangaLabels() {
        listOf("Novel", "Light Novel", "One-shot", "Doujinshi", "OEL", "Digital")
            .forEach { value ->
                assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue(value))
            }
    }
}
