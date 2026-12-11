package tachiyomi.domain.manga.model

import kotlinx.serialization.Serializable

@Serializable
data class ExtraInfo(val label: String, val value: String)
