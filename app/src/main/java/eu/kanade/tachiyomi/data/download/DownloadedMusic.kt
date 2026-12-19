package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.source.model.Page
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Tracks a downloaded chapter plays, saved as [FILE] next to its pages. */
@Serializable
class DownloadedMusic(val tracks: List<Track>) {

    /** [file] plays from page index [start] up to, not including, [end]. */
    @Serializable
    class Track(val file: String, val start: Int, val end: Int)

    fun fileFor(pageIndex: Int): String? = tracks.firstOrNull { pageIndex >= it.start && pageIndex < it.end }?.file

    companion object {
        const val FILE = "music.json"

        fun isMusicFile(name: String) = name == FILE || name.startsWith("music_")

        fun decode(text: String): DownloadedMusic = Json.decodeFromString(text)

        fun encode(music: DownloadedMusic): String = Json.encodeToString(music)

        /** Groups consecutive pages with the same [Page.musicKey] into tracks. */
        fun trackRanges(pages: List<Page>): List<Pair<Page, IntRange>> {
            val ranges = mutableListOf<Pair<Page, IntRange>>()
            var startIndex = 0
            for (index in 1..pages.size) {
                val previous = pages[index - 1].musicKey
                if (index == pages.size || pages[index].musicKey != previous) {
                    if (previous != null) ranges += pages[startIndex] to (startIndex until index)
                    startIndex = index
                }
            }
            return ranges
        }
    }
}
