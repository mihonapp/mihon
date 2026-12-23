package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.source.model.Page
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class DownloadedMusicTest {

    @Test
    fun `groups consecutive pages of a track and skips silent pages`() {
        val musicKeys = listOf("a", "a", null, "b", "b", "a", null)
        val pages = musicKeys.map { Page(musicKey = it) }

        val ranges = DownloadedMusic.trackRanges(pages).map { (firstPage, range) -> pages.indexOf(firstPage) to range }

        ranges shouldBe listOf(0 to 0..1, 3 to 3..4, 5 to 5..5)
    }

    @Test
    fun `finds the file of a page`() {
        val music = DownloadedMusic(listOf(DownloadedMusic.Track("music_01.mp3", 0, 2)))

        music.fileFor(1) shouldBe "music_01.mp3"
        music.fileFor(2) shouldBe null
    }
}
