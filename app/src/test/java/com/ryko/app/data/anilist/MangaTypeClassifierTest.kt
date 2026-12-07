package com.ryko.app.data.anilist

import org.junit.Assert.assertEquals
import org.junit.Test

class MangaTypeClassifierTest {
    @Test
    fun mapsOnlyExplicitMangaUpdatesTypes() {
        assertEquals(MangaType.MANGA, MangaTypeClassifier.typeFromApiValue("Manga"))
        assertEquals(MangaType.MANHWA, MangaTypeClassifier.typeFromApiValue("Manhwa"))
        assertEquals(MangaType.MANHUA, MangaTypeClassifier.typeFromApiValue("Manhua"))
    }

    @Test
    fun doesNotInferTypeFromLanguageOrPlatformWords() {
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Japanese"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Korean"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Chinese"))
        assertEquals(MangaType.UNKNOWN, MangaTypeClassifier.typeFromApiValue("Webtoon"))
    }

    @Test
    fun normalizesTitlesForStrictExactMatching() {
        assertEquals(
            MangaTypeClassifier.normalizeTitle("The King's Avatar!"),
            MangaTypeClassifier.normalizeTitle("the kings avatar")
        )
    }
}
