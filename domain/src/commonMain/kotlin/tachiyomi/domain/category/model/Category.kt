package tachiyomi.domain.category.model

import eu.kanade.tachiyomi.source.model.PlatformSerializable

data class Category(
    val id: Long,
    val name: String,
    val order: Long,
    val flags: Long,
) : PlatformSerializable {

    val isSystemCategory: Boolean = id == UNCATEGORIZED_ID

    companion object {
        const val UNCATEGORIZED_ID = 0L
    }
}
