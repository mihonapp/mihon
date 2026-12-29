package tachiyomi.domain.manga.model

import kotlinx.serialization.Serializable

@Serializable
data class ExternalLink(val label: String, val url: String, val language: String? = null)
