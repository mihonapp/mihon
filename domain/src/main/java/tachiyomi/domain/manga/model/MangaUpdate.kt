package tachiyomi.domain.manga.model

import mihon.domain.common.PartialUpdate
import kotlin.time.Instant

class MangaUpdate(val id: Long, block: MangaUpdate.() -> Unit) : PartialUpdate() {
    var favoriteAt: Instant? by field(null)
    var lastUpdate: Instant? by field(null)
    var nextUpdate: Instant? by field(null)
    var fetchInterval: Int? by field(null)
    var viewerFlags: Long? by field(null)
    var chapterFlags: Long? by field(null)
    var coverLastModified: Instant? by field(null)
    var notes: String? by field(null)
    var customTitle: String? by field(null)
    var customAuthor: String? by field(null)
    var customArtist: String? by field(null)
    var customDescription: String? by field(null)
    var customGenre: List<String>? by field(null)
    var customStatus: MangaStatus? by field(null)

    init {
        block()
    }
}
