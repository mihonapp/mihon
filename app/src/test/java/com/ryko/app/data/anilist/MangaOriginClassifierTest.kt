package com.ryko.app.data.anilist

import org.junit.Assert.assertEquals
import org.junit.Test

class MangaOriginClassifierTest {

    @Test
    fun mapsJapaneseKoreanAndChineseOrigins() {
        assertEquals(MangaOriginType.MANGA, MangaOriginClassifier.typeFromCountry("JP"))
        assertEquals(MangaOriginType.MANHWA, MangaOriginClassifier.typeFromCountry("KR"))
        assertEquals(MangaOriginType.MANHUA, MangaOriginClassifier.typeFromCountry("CN"))
        assertEquals(MangaOriginType.MANHUA, MangaOriginClassifier.typeFromCountry("TW"))
        assertEquals(MangaOriginType.MANHUA, MangaOriginClassifier.typeFromCountry("HK"))
    }

    @Test
    fun mapsOriginalLanguageFallback() {
        assertEquals(MangaOriginType.MANGA, MangaOriginClassifier.typeFromOriginalLanguage("ja"))
        assertEquals(MangaOriginType.MANHWA, MangaOriginClassifier.typeFromOriginalLanguage("ko"))
        assertEquals(MangaOriginType.MANHUA, MangaOriginClassifier.typeFromOriginalLanguage("zh"))
        assertEquals(MangaOriginType.MANHUA, MangaOriginClassifier.typeFromOriginalLanguage("zh-hk"))
    }

    @Test
    fun doesNotGuessUnsupportedOrigins() {
        assertEquals(MangaOriginType.UNKNOWN, MangaOriginClassifier.typeFromCountry("US"))
        assertEquals(MangaOriginType.UNKNOWN, MangaOriginClassifier.typeFromCountry(null))
        assertEquals(MangaOriginType.UNKNOWN, MangaOriginClassifier.typeFromOriginalLanguage("en"))
        assertEquals(MangaOriginType.UNKNOWN, MangaOriginClassifier.typeFromOriginalLanguage(null))
    }
}
