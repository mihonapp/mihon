package eu.kanade.domain.manga.model

import eu.kanade.tachiyomi.ui.reader.setting.TranslationSettings
import io.kotest.matchers.shouldBe
import mihon.core.translation.TranslationModel
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.Manga

class MangaTranslationTest {

    private val manga = Manga.create()

    @Test
    fun `only titles marked as English are in English`() {
        listOf("Title [English]", "[Artist] Title [ENG] [Digital]", "Title (English)", "Title 【eng】").forEach {
            manga.copy(title = it).isInEnglish shouldBe true
        }
        listOf("Title", "제목 [Korean]", "Title [Raw]", "English Teacher", "[English Tea Club] Title", "Title [End]")
            .forEach { manga.copy(title = it).isInEnglish shouldBe false }
        manga.copy(title = "제목 [Korean]", language = "en", genre = listOf("English")).isInEnglish shouldBe false
    }

    @Test
    fun `flags don't get in each other's way`() {
        val flags = TranslationFlags.translatePages.getValue(false) or
            TranslationFlags.showStatus.getValue(true) or
            TranslationFlags.model.getValue(TranslationModel.Fast) or
            0x3F
        val changed = manga.copy(viewerFlags = flags)
        changed.translatePages shouldBe false
        changed.showTranslationStatus shouldBe true
        changed.translationModel shouldBe TranslationModel.Fast
        changed.readingMode shouldBe 0x07
        changed.readerOrientation shouldBe 0x38

        manga.translatePages shouldBe null
        manga.showTranslationStatus shouldBe null
        manga.translationModel shouldBe null
    }

    @Test
    fun `what's picked for a series goes first`() {
        val settings = TranslationSettings(
            translatePages = true,
            skipEnglish = true,
            showStatus = true,
            showText = false,
            model = TranslationModel.Quality,
        )
        val english = manga.copy(title = "Title [English]")
        val turnedOn = english.copy(viewerFlags = TranslationFlags.translatePages.getValue(true))
        val turnedOff = manga.copy(viewerFlags = TranslationFlags.translatePages.getValue(false))

        settings.resolvedFor(manga).translatePages shouldBe true
        settings.resolvedFor(english).translatePages shouldBe false
        settings.copy(skipEnglish = false).resolvedFor(english).translatePages shouldBe true
        settings.resolvedFor(turnedOn).translatePages shouldBe true
        settings.resolvedFor(turnedOff).translatePages shouldBe false
        settings.copy(translatePages = false).resolvedFor(turnedOn).translatePages shouldBe true
    }
}
