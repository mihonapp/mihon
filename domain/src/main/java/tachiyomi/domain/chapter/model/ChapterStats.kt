package tachiyomi.domain.chapter.model

import kotlinx.serialization.Serializable

@Serializable
data class ChapterStats(val views: Long? = null, val likes: Long? = null)
