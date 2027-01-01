@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import mihon.core.common.MangaOrdinal
import mihon.core.common.extensions.EMPTY

class SChapterImpl : SChapter {

    override lateinit var url: String

    override lateinit var name: String

    override var volume: String? = "nan"

    // Backed by number, so an extension that edits only chapter_number on a chapter the app passed in still updates it.
    @Deprecated("Provide SChapter.number instead")
    override var chapter_number: Float
        get() {
            val number = MangaOrdinal.parse(number ?: return -2f)
            return if (number.isKnown) number.value.toFloat() else -1f
        }
        set(value) {
            number = when {
                value == -2f -> null
                value.isFinite() && value > -1f -> MangaOrdinal.of(value.toDouble()).toString()
                else -> "nan"
            }
        }

    override var number: String? = "nan"

    // Backed by scanlators, so an extension that edits only scanlator on a chapter the app passed in still updates them
    @Deprecated("Provide SChapter.scanlators instead")
    override var scanlator: String?
        get() = scanlators.joinToString().ifEmpty { null }
        set(value) {
            scanlators = listOfNotNull(value?.trim()?.ifEmpty { null })
        }

    override var scanlators: List<String> = emptyList()

    override var date_upload: Long = 0

    override var language: String? = null

    override var contentAccess: SChapter.ContentAccess = SChapter.ContentAccess.Open

    override var note: String? = null

    override var stats: SChapter.Stats = SChapter.Stats()

    override var hasMusic: Boolean = false

    override var memo: JsonObject = JsonObject.EMPTY

    override var thumbnail: SChapter.Thumbnail? = null
}
