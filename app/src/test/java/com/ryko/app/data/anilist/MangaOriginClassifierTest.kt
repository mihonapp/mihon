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
    fun nonExactCandidateCannotCreateConflictWithExactCatalogueEvidence() {
        val result = resolveCatalogueEvidence(
            listOf(
                CatalogueTypeEvidence("MyAnimeList", MangaType.MANHWA, true, "MAL ID 123"),
                CatalogueTypeEvidence("MangaUpdates title candidate", MangaType.MANGA, false, "same title/year candidate")
            )
        )
        assertEquals(MangaType.MANHWA, result.type)
        assertEquals(MangaClassificationStatus.SUPPORTED, result.status)
    }

    @Test
    fun providerEvidenceIsSupportedButNotMistakenForTwoCatalogueConfirmations() {
        val evidence = ExclusiveProviderRegistry.classify(
            listOf(AniExternalLink(
                site = "MANGA Plus",
                url = "https://mangaplus.shueisha.co.jp/titles/100",
                type = "MANGA"
            ))
        ).map {
            CatalogueTypeEvidence("Provider: ${it.providerName}", it.type, true, it.scopeNote)
        }
        val result = resolveCatalogueEvidence(evidence)
        assertEquals(MangaType.MANGA, result.type)
        assertEquals(MangaClassificationStatus.SUPPORTED, result.status)
    }

    @Test
    fun providerAndCatalogueConflictRequiresReview() {
        val provider = ExclusiveProviderRegistry.classify(
            listOf(AniExternalLink(
                site = "MANGA Plus",
                url = "https://mangaplus.shueisha.co.jp/titles/100",
                type = "MANGA"
            ))
        ).map {
            CatalogueTypeEvidence("Provider: ${it.providerName}", it.type, true, it.scopeNote)
        }
        val result = resolveCatalogueEvidence(
            provider + CatalogueTypeEvidence("MyAnimeList", MangaType.MANHWA, true, "MAL ID 123")
        )
        assertEquals(MangaType.UNKNOWN, result.type)
        assertEquals(MangaClassificationStatus.REVIEW, result.status)
    }

    @Test
    fun lookalikeHostAndNonCanonicalProviderPathsAreRejected() {
        val links = listOf(
            AniExternalLink("MANGA Plus", "https://mangaplus.shueisha.co.jp.evil.example/titles/100", "MANGA"),
            AniExternalLink("MANGA Plus", "https://mangaplus.shueisha.co.jp/creators/100", "MANGA"),
            AniExternalLink("WEBTOON", "https://www.webtoons.com/en/series/example/list?title_no=1", "MANGA")
        )
        assertTrue(ExclusiveProviderRegistry.classify(links).isEmpty())
    }

    @Test
    fun providerRuleRequiresRecognizedSiteLabel() {
        val links = listOf(
            AniExternalLink("Unknown", "https://mangaplus.shueisha.co.jp/titles/100", "MANGA")
        )
        assertTrue(ExclusiveProviderRegistry.classify(links).isEmpty())
    }


    @Test
    fun directAniListExternalLinksResolveCatalogueIdsWithoutMangaDex() {
        val ids = extractAniListLinkedCatalogueIds(
            listOf(
                AniExternalLink("MyAnimeList", "https://myanimelist.net/manga/12345/Example", "INFO"),
                AniExternalLink("MangaUpdates", "https://www.mangaupdates.com/series/67890/example", "INFO"),
                AniExternalLink("Kitsu", "https://kitsu.io/manga/24680", "INFO")
            )
        )
        assertEquals(12345, ids.malId)
        assertEquals(67890, ids.mangaUpdatesId)
        assertEquals("24680", ids.kitsuReference)
        assertFalse(ids.conflictingIds)
    }

    @Test
    fun conflictingAniListExternalIdsAreDetected() {
        val ids = extractAniListLinkedCatalogueIds(
            listOf(
                AniExternalLink("MyAnimeList", "https://myanimelist.net/manga/12345/One", "INFO"),
                AniExternalLink("MyAnimeList", "https://myanimelist.net/manga/54321/Two", "INFO")
            )
        )
        assertTrue(ids.conflictingIds)
        assertEquals(null, ids.malId)
    }

    @Test
    fun untrustedHostsCannotSupplyCatalogueIds() {
        val ids = extractAniListLinkedCatalogueIds(
            listOf(
                AniExternalLink("MyAnimeList", "https://myanimelist.net.evil.example/manga/12345", "INFO"),
                AniExternalLink("MangaUpdates", "http://mangaupdates.com/series/67890", "INFO")
            )
        )
        assertEquals(null, ids.malId)
        assertEquals(null, ids.mangaUpdatesId)
    }

    @Test
    fun unsupportedTypesDoNotBecomeMangaLabels() {
        listOf("Novel", "Light Novel", "One-shot", "Doujinshi", "OEL", "Digital")
            .forEach { value ->
                assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue(value))
            }
    }
}
