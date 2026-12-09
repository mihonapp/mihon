@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import mihon.core.common.extensions.EMPTY
import java.math.RoundingMode

class SChapterImpl : SChapter {

    override lateinit var url: String

    override lateinit var name: String

    override var volume: String? = "nan"

    // Backed by number, so an extension that edits only chapter_number on a chapter the app passed in still updates it.
    @Deprecated("Provide SChapter.number instead")
    override var chapter_number: Float
        get() {
            val numberString = number?.ifEmpty { null } ?: return -1f
            val letter = numberString.last().takeIf { it.isLetter() }
            val value = numberString.removeSuffix(letter?.toString().orEmpty()).toFloatOrNull() ?: return -1f
            val tenths = letter?.let { it - 'a' + 1 }
            return if (tenths != null && tenths < 10 && '.' !in numberString) value + tenths / 10f else value
        }
        set(value) {
            val isKnown = value.isFinite() && (value > -1f || value == -2f)
            number = if (isKnown) {
                value.toBigDecimal().setScale(3, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()
            } else {
                "nan"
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
