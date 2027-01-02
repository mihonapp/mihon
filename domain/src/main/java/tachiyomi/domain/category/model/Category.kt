package tachiyomi.domain.category.model

import java.io.Serializable

data class Category(
    val id: Long,
    val name: String,
    val order: Long,
    val flags: Long,
) : Serializable {

    val isSystemCategory: Boolean = id == UNCATEGORIZED_ID

    companion object {
        const val UNCATEGORIZED_ID = 0L

        const val TAP_TO_TRANSLATE_ID = -2L

        /** Holds the English versions of translated entries. Only the library shows it, so it isn't stored. */
        val TAP_TO_TRANSLATE = Category(id = TAP_TO_TRANSLATE_ID, name = "", order = Long.MAX_VALUE, flags = 0)
    }
}
