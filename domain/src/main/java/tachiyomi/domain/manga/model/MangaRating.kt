package tachiyomi.domain.manga.model

import kotlinx.serialization.Serializable

/** [score] is from 0 to 100. */
@Serializable
data class MangaRating(val score: Int, val votes: Int? = null)
