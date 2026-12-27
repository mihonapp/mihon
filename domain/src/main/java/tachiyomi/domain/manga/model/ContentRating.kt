package tachiyomi.domain.manga.model

enum class ContentRating(val code: Int) {
    Everyone(0),
    Teen(1),
    Mature(2),
    Adults(3),
    ;

    companion object {
        fun fromCode(code: Int): ContentRating? = entries.find { it.code == code }
    }
}
