package tachiyomi.domain.chapter.model

import kotlinx.serialization.Serializable

@Serializable
data class ChapterThumbnail(val url: String, val aspectRatio: Double = 1.0) {

    companion object {
        /** Clamps the aspect ratio as tachiyomix documents. */
        fun of(url: String?, aspectRatio: Double): ChapterThumbnail? = url?.takeIf { it.isNotBlank() }?.let {
            val validRatio = aspectRatio.takeIf { ratio -> ratio.isFinite() } ?: 1.0
            ChapterThumbnail(it, validRatio.coerceIn(0.5, 2.0))
        }
    }
}
