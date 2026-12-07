package com.ryko.app.data.anilist

import org.junit.Assert.assertEquals
import org.junit.Test

class MangaOriginClassifierTest {

    @Test
    fun acceptsOnlyExplicitCatalogueTypeLabels() {
        assertEquals(MangaType.MANGA, MangaTypeClassifier.typeFromApiValue("Manga"))
        assertEquals(MangaType.MANHWA, MangaTypeClassifier.typeFromApiValue("Manhwa"))
        assertEquals(MangaType.MANHUA, MangaTypeClassifier.typeFromApiValue("Manhua"))
    }

    @Test
    fun countryAndLanguageHintsAreNotClassificationEvidence() {
        listOf("JP", "KR", "CN", "TW", "HK", "ja", "ko", "zh", "zh-hk", "en")
            .forEach { hint ->
                assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue(hint))
            }
    }

    @Test
    fun mangaDexLanguageIsOnlyARecognizedCorroboratingSignal() {
        assertEquals(MangaType.MANGA, MangaTypeClassifier.typeFromMangaDexLanguage("ja"))
        assertEquals(MangaType.MANHWA, MangaTypeClassifier.typeFromMangaDexLanguage("ko"))
        assertEquals(MangaType.MANHUA, MangaTypeClassifier.typeFromMangaDexLanguage("zh"))
        assertEquals(MangaType.MANHUA, MangaTypeClassifier.typeFromMangaDexLanguage("zh-hk"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromMangaDexLanguage("en"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromMangaDexLanguage(null))
    }

    @Test
    fun platformLabelsAreNotClassificationEvidence() {
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Webtoon"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Digital"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue(null))
    }
}
